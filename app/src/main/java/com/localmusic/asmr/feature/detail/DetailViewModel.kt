package com.localmusic.asmr.feature.detail

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MediaItem
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMapper
import com.localmusic.asmr.data.remote.AsmrApi
import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.data.remote.LyricResolver
import com.localmusic.asmr.data.remote.NoSeFilter
import com.localmusic.asmr.data.remote.RemoteLyricsLoader
import com.localmusic.asmr.data.remote.StreamUrlResolver
import com.localmusic.asmr.data.remote.SubtitleFetcher
import com.localmusic.asmr.data.remote.TrackKind
import com.localmusic.asmr.data.remote.TrackTree
import com.localmusic.asmr.data.remote.dto.ItemNeighborsRequest
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.data.download.DownloadPlan
import com.localmusic.asmr.data.settings.SettingsStore
import com.localmusic.asmr.feature.image.ImageRef
import com.localmusic.asmr.playback.MediaItemFactory
import com.localmusic.asmr.playback.PlaybackIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 字幕行点开时的行内预览 */
data class SubtitlePreview(val title: String, val text: String?)

data class DetailUiState(
    val work: WorkDto,
    val loading: Boolean = true,
    val error: ErrorCode? = null,
    val tracks: List<FlatTrack> = emptyList(),
    /** 当前选中的组；null = 还没选（首帧）或这个作品一条音轨都没有 */
    val group: DetailGroup? = null,
    val preview: SubtitlePreview? = null,
    /**
     * 设置项「隐藏无效果音音频」（R19，默认关）。
     *
     * 开着时详情页不列无SE 的音轨，**队列与下载清单一起跟着少**——
     * 否则会出现"列表里看不见、点下一首却播到了"这种前后不一致。
     */
    val hideNoSe: Boolean = false,
    /**
     * 相似作品（R25）：`item-neighbors` 首屏最多 20 条（与网站一致）。
     * 空列表表示没有相似作品（或请求失败），界面不显示「相似作品」chip。
     */
    val neighbors: List<WorkDto> = emptyList(),
    /** 下半区当前是否切到「相似作品」列表（详情页内 tab，R25） */
    val showSimilar: Boolean = false,
) {
    /**
     * 详情页真正要渲染的音轨（R19）。
     *
     * 分组的 chip 与行都读它，所以隐藏后 chip 上的数字也是真实可见的条数。
     * 字幕/图片不受影响：它们是文件，没有"有没有效果音"这回事。
     */
    val shownTracks: List<FlatTrack>
        get() = if (hideNoSe) tracks.filterNot { NoSeFilter.isNoSe(it) } else tracks

    /** 被隐藏掉的无SE 音频条数，0 表示没隐藏（界面据此决定要不要提示） */
    val hiddenNoSeCount: Int get() = tracks.size - shownTracks.size

    val audios: List<FlatTrack> get() = shownTracks.filter { it.kind == TrackKind.AUDIO }
    val subtitles: List<FlatTrack> get() = tracks.filter { it.kind == TrackKind.SUBTITLE }
    val images: List<FlatTrack> get() = tracks.filter { it.kind == TrackKind.IMAGE }

    /** 这个作品实际有的组，已按 PRD §6.1 排好序（PRD FR-D5：有才显示） */
    val groups: List<DetailGroup> get() = DetailFormat.groups(shownTracks)

    /** 当前组下的内容 */
    val visible: List<FlatTrack>
        get() = group?.let { DetailFormat.tracksOf(shownTracks, it) }.orEmpty()

    /** 某一组有多少条（chip 上的数字；与 [visible] 同一口径） */
    fun countOf(target: DetailGroup): Int = DetailFormat.tracksOf(shownTracks, target).size
}

/**
 * 当前选中的 chip 必须仍然是"存在的组"（R19）。
 *
 * 隐藏无SE 之后，只有无SE 版的那个格式会**整个消失**（例如只剩 `WAV_無SE`），
 * 这时要把 group 落到还存在的最高优先级组，否则页面会停在"选中的组一行都没有"。
 * 放在文件级（不是 ViewModel 的成员）是为了能单测，见 `DetailNoSeStateTest`。
 */
internal fun DetailUiState.reconciled(): DetailUiState {
    val current = groups
    return if (group != null && group in current) this else copy(group = current.firstOrNull())
}

/**
 * 详情页。
 *
 * 头部先用列表页传进来的 [WorkDto] 立即渲染（两者字段同构，TDD §5.1），
 * 再异步拉一次 `/api/work/{id}` 把**缺的字段**补上（[mergeWork]）：
 * 列表接口偶尔少给几个字段，头部就整片空白（R2 反馈 #4）。
 * 不阻塞首帧，所以 hero 不会白一片；列表那边字段齐全时这次合并是空操作。
 */
class DetailViewModel(
    private val work: WorkDto,
    private val api: AsmrApi,
    private val resolver: StreamUrlResolver,
    private val fetcher: SubtitleFetcher,
    /** 歌词装载与播放器侧共用同一份实现（R11）：详情页只管"把整层交给它" */
    private val lyricsLoader: RemoteLyricsLoader,
    /** 只用来读「隐藏无效果音音频」这个开关（R19） */
    private val settings: SettingsStore,
) : ViewModel() {

    private val _state = MutableStateFlow(DetailUiState(work = work))
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    /** 相似作品只请求一次（首屏 20 条）；id 为 0 时等详情合并出 id 后再补一次 */
    private var neighborsRequested = false

    init {
        load()
        fetchWorkInfo()
        loadNeighbors()
        viewModelScope.launch {
            settings.hideNoSe.collect { hide ->
                // 隐藏后当前 chip 可能整个消失（该格式只有无SE 版），要跟着落到还存在的组上
                _state.update { it.copy(hideNoSe = hide).reconciled() }
            }
        }
    }

    /**
     * 头部兜底（R2 反馈 #4 / R3 反馈 #1）。
     *
     * 失败不弹错误条：这只是"补字段"，主数据已经在手上了。
     * 但 R3 又出现"第一次正常、后来头部整片空白"，说明**一次失败就认命**太脆：
     * 列表 DTO 稀疏 + 这一次 `/api/work` 恰好挂掉，头部就只剩封面。
     * 所以改成最多试 [WORK_INFO_ATTEMPTS] 次，以"标题是否补上"为验收标准提前收工。
     */
    private fun fetchWorkInfo() {
        viewModelScope.launch {
            repeat(WORK_INFO_ATTEMPTS) { attempt ->
                val fresh = runCatching { api.work(work.id) }
                    .onFailure { Log.w(TAG, "work(${work.id}) fetch failed (attempt ${attempt + 1})", it) }
                    .getOrNull()
                if (fresh != null) {
                    _state.update { it.copy(work = mergeWork(it.work, fresh)) }
                    // 稀疏 DTO 的 id 为 0 时，合并出真实 id 后再取相似作品
                    loadNeighbors()
                }
                // 标题补上了就说明这次拿到了完整详情，不用再打接口
                if (!_state.value.work.title.isNullOrBlank()) return@launch
                if (attempt < WORK_INFO_ATTEMPTS - 1) delay(WORK_INFO_RETRY_MS)
            }
            Log.w(TAG, "work(${work.id}) 头部字段始终不完整，只能按列表数据渲染")
        }
    }

    /**
     * 相似作品（R25）：`POST api/recommender/item-neighbors`，只取首屏 20 条（网站同样只显示 20 条）。
     *
     * 这是辅助内容：失败只记日志、不弹错误条——没有数据就不显示「相似作品」chip，
     * 不打断详情页主流程（与 [fetchWorkInfo] 的静默兜底同一口径）。
     */
    private fun loadNeighbors() {
        if (neighborsRequested) return
        val id = _state.value.work.id
        if (id <= 0L) return
        neighborsRequested = true
        viewModelScope.launch {
            try {
                val response = api.itemNeighbors(ItemNeighborsRequest(itemId = id))
                val works = response.works.orEmpty().filter { it.id != 0L }
                if (works.isNotEmpty()) _state.update { it.copy(neighbors = works) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "neighbors($id) fetch failed", e)
            }
        }
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val nodes = api.tracks(work.id)
                val flat = TrackTree.flatten(nodes)
                _state.update { it.copy(loading = false, tracks = flat, error = null).reconciled() }
            } catch (e: Exception) {
                Log.e(TAG, "tracks(${work.id}) failed", e)
                _state.update { it.copy(loading = false, error = ErrorMapper.of(e)) }
            }
        }
    }

    fun selectGroup(group: DetailGroup) =
        _state.update { it.copy(group = group, showSimilar = false) }

    /** 切到「相似作品」列表（R25，详情页内 tab）；没有相似作品时不动 */
    fun selectSimilar() {
        if (_state.value.neighbors.isEmpty()) return
        _state.update { it.copy(showSimilar = true) }
    }

    /**
     * TDD §14：「音轨 `streamUrl` 全空 → 该行置灰」。
     *
     * 判据不能只看 `streamUrl`：第三级兜底是按 hash 拼 `api/media/stream`，
     * 只要 hash 在就还有救。三个都没有才是真的播不了。
     */
    fun canPlay(track: FlatTrack): Boolean = TrackTree.canResolve(track)

    /**
     * 图片这类**非音频**节点的取流地址。
     *
     * `TrackTree.flatten` 的 `streamUrl` 来自 `node.mediaStreamUrl`，实测只有音频节点有值；
     * 图片 chip 的网格直接拿它当 model，格子就是一片空白灰块（R3 真机 c10 截图）。
     * 这里退回三级候选链：图片同样能按 hash 拼 `api/media/stream`。
     */
    fun fileUrl(track: FlatTrack): String? =
        track.streamUrl?.takeIf { it.isNotBlank() } ?: resolver.candidates(track).firstOrNull()

    /**
     * 图片 chip 的整批图（查看器用）。
     *
     * 批次 = **当前作品的全部图片**，不是当前可见页——左右滑能一直滑到底。
     * 地址走 `fileUrl` 的三级候选链（图片节点没有 `mediaStreamUrl`，R3 教训）；
     * 取不到地址的直接跳过，不让一个坏节点把整批截断。
     */
    fun imageRefs(): List<ImageRef> = _state.value.images.mapNotNull { track ->
        val model = fileUrl(track) ?: return@mapNotNull null
        ImageRef(
            title = track.title,
            model = model,
            downloadUrl = track.downloadUrl,
            sizeBytes = track.size,
            key = track.hash ?: "${track.folderPath}/${track.title}",
        )
    }

    /** 起播需要的东西：队列、起点、以及每条音轨的**全部**候选地址（供失败降级） */
    data class Playback(
        val items: List<MediaItem>,
        val startIndex: Int,
        val fallbacks: Map<String, List<String>>,
    )

    /**
     * 点某条音轨：把**同一格式分支**的音频整张入队，从这条开始。
     *
     * 两个容易错的地方：
     * 1. 不跨分支混排（`decisions/009`）：`hash` 与前缀目录强相关，混排会让进度和封面串台；
     * 2. **下标必须从最终 items 求**，不能从过滤前的列表求——中间任何一条被跳过，
     *    下标就右移，表现为"点 A 播 B"。
     */
    fun buildPlayback(track: FlatTrack): Playback? {
        // 用 shownTracks：隐藏无SE 时队列里也不能有它们，否则"列表看不见却播到了"（R19）
        val queue = TrackTree.playableQueue(_state.value.shownTracks, track.folderPath)
        if (queue.isEmpty()) return null
        // 用 state 里的 work，不是构造时那份：详情接口合并回来的社团名/封面才是完整的
        val work = _state.value.work

        val items = ArrayList<MediaItem>(queue.size)
        val fallbacks = HashMap<String, List<String>>(queue.size)

        queue.forEach { entry ->
            val hash = entry.hash ?: return@forEach
            val urls = resolver.candidates(entry)
            val first = urls.firstOrNull() ?: return@forEach
            val mediaId = PlaybackIds.remote(hash)
            fallbacks[mediaId] = urls
            items += MediaItemFactory.remote(
                hash = hash,
                title = entry.title,
                artist = work.name,
                streamUrl = first,
                // 用 mainCoverUrl：sam 是采样图，铺到播放页整屏会明显糊（S5 修复轮）
                coverUrl = work.mainCoverUrl ?: work.samCoverUrl,
                // 作品 id 随条目走：重启后靠它重新配字幕（R11）
                workId = work.id,
            )
        }
        if (items.isEmpty()) return null

        // 下标必须从最终 items 求（上面的 queue 可能跳过了没有地址的条目），
        // 否则表现为"点 A 播 B"。hash 为空时 target 为 null，一定落不到任何一条上。
        val target = track.hash?.let(PlaybackIds::remote)
        val index = items.indexOfFirst { it.mediaId == target }.coerceAtLeast(0)
        return Playback(items, index, fallbacks)
    }

    /**
     * FR-D6a：点字幕行。
     *
     * @return 这条字幕对应的音频（找到就能直接播并进歌词）；null 表示没有对应音频，
     *         此时调用 [loadPreview] 在行内展开文本预览。
     */
    fun audioFor(subtitle: FlatTrack): FlatTrack? =
        _state.value.audios.firstOrNull { audio ->
            LyricResolver.resolve(audio, _state.value.tracks)?.hash == subtitle.hash
        }

    fun loadPreview(subtitle: FlatTrack) {
        _state.update { it.copy(preview = SubtitlePreview(subtitle.title, null)) }
        viewModelScope.launch {
            val url = resolver.candidates(subtitle).firstOrNull()
            val text = url?.let { fetcher.fetch(it) }
            _state.update {
                it.copy(
                    preview = SubtitlePreview(
                        title = subtitle.title,
                        // 预览只看前 800 字，够判断是不是你要的那份，也不至于卡顿
                        text = text?.take(800) ?: "",
                    )
                )
            }
        }
    }

    fun dismissPreview() = _state.update { it.copy(preview = null) }

    // ---------------- 下载（S7） ----------------

    /**
     * 面板里能选的组：只列音/视频，字幕与图片不单独成任务（它们跟着任一任务全量下载）。
     *
     * 读 `shownTracks`：某一格式**全是**无SE 版时，隐藏后这一组连入口都不该出现（R19）。
     */
    fun downloadableGroups(): List<DetailGroup> =
        DetailFormat.downloadableGroups(_state.value.shownTracks)

    /** 下载面板 chip 上的条数：与详情页 chip 同一个口径（`DetailUiState.countOf`） */
    fun countOf(group: DetailGroup): Int = _state.value.countOf(group)

    /** 面板默认勾选：当前 chip 在可下载组里就用它，否则回退到优先级最高的那个 */
    fun defaultDownloadGroup(): DetailGroup? {
        val groups = downloadableGroups()
        return _state.value.group?.takeIf { it in groups } ?: groups.firstOrNull()
    }

    /**
     * 生成下载清单。
     *
     * 地址优先级：`mediaDownloadUrl`（CDN 直链，带 `Content-Disposition`）→ 三级候选链。
     * 前者是"存下来"的地址，后者是"边下边播"的地址，虽然字节一样，但前者不会被 302 绕一圈。
     */
    fun buildDownloadPlan(group: DetailGroup): DownloadPlan? {
        val snapshot = _state.value
        val work = snapshot.work
        val plan = DownloadPlan.from(
            // 传 shownTracks：隐藏无SE 时下载清单里也不该出现它们（用户 2026-11-21 口径：
            // "隐藏后下载包跟着一起过滤"）。字幕随之按"与所选音频同名"自然落选，
            // 图片仍全量（它们是文件，与效果音无关）。
            tracks = snapshot.shownTracks,
            includePrimary = { DetailFormat.groupOf(it) == group },
            workId = work.id,
            sourceId = work.source_id,
            title = work.title,
            groupKey = group.name,
            coverUrl = work.mainCoverUrl ?: work.samCoverUrl,
            coverThumbUrl = work.thumbnailCoverUrl ?: work.samCoverUrl,
            resolveUrl = { track -> track.downloadUrl ?: fileUrl(track) },
        )
        return plan.takeIf { !it.isEmpty }
    }

    /**
     * 起播后**整层**预取歌词，与本地对齐。
     *
     * 只取当前一首的话，播到第二首歌词页就永远是空的（`onMediaItemTransition` 没人管）。
     * 实际装载交给 [RemoteLyricsLoader]——重启后 `PlaybackConnection` 调的是同一个入口，
     * 两条路不会各有一份"字幕怎么配"的实现（R11）。
     */
    fun loadLayerLyrics(startTrack: FlatTrack) {
        val snapshot = _state.value
        // 与 buildPlayback 同一口径：队列里有什么就预取什么
        val queue = TrackTree.playableQueue(snapshot.shownTracks, startTrack.folderPath)
        val hashes = queue.mapNotNull { it.hash }
        if (hashes.isEmpty()) return

        // work.id 在稀疏 DTO 上可能是 0，那时按 hash 第一段反解（TDD §5.2：hash = {workId}/{fileId}）
        val workId = snapshot.work.id.takeIf { it > 0L }
            ?: PlaybackIds.workIdOf(startTrack.hash)
            ?: return

        // 音轨树已经在手上，**先同步写进装载器**再启动协程：
        // 点播那一瞬播放器侧也会触发一次装载（`PlaybackConnection.syncState`），
        // 让它直接命中缓存，不要把同一份 `/api/tracks` 拉两遍（R11 真机验出过一次）
        lyricsLoader.remember(workId, snapshot.tracks)
        viewModelScope.launch {
            runCatching { lyricsLoader.load(workId, hashes, snapshot.tracks) }
                .onSuccess { count -> Log.i(TAG, "work=$workId 预取歌词 $count 条") }
                .onFailure { Log.w(TAG, "work=$workId 预取歌词失败（不影响播放）", it) }
        }
    }

    companion object {
        private const val TAG = "Detail"

        /** 头部兜底最多打几次 `/api/work`（R3 反馈 #1：一次失败就整片空白太脆） */
        private const val WORK_INFO_ATTEMPTS = 3

        /** 两次重试之间的间隔，别把被限流的接口打得更狠 */
        private const val WORK_INFO_RETRY_MS = 800L

        fun factory(
            work: WorkDto,
            api: AsmrApi,
            resolver: StreamUrlResolver,
            fetcher: SubtitleFetcher,
            lyricsLoader: RemoteLyricsLoader,
            settings: SettingsStore,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { DetailViewModel(work, api, resolver, fetcher, lyricsLoader, settings) }
        }
    }
}
