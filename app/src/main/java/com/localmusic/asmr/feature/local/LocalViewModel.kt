package com.localmusic.asmr.feature.local

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MediaItem
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.lyric.LyricParser
import com.localmusic.asmr.data.local.LocalEntry
import com.localmusic.asmr.data.local.LocalLyricMatch
import com.localmusic.asmr.data.local.LocalSearch
import com.localmusic.asmr.data.local.MediaKind
import com.localmusic.asmr.data.local.sortEntries
import com.localmusic.asmr.data.local.visibleEntries
import com.localmusic.asmr.data.local.visibleSignature
import com.localmusic.asmr.data.progress.progressKeyOf
import com.localmusic.asmr.data.settings.RootDir
import com.localmusic.asmr.di.AppContainer
import com.localmusic.asmr.feature.image.ImageRef
import com.localmusic.asmr.playback.MediaItemFactory
import com.localmusic.asmr.playback.PlaybackIds
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LocalPhase { NO_PERMISSION, LOADING, EMPTY, CONTENT }

data class Crumb(val docId: String, val name: String)

data class LocalUiState(
    val phase: LocalPhase = LocalPhase.LOADING,
    val crumbs: List<Crumb> = emptyList(),
    val entries: List<LocalEntry> = emptyList(),
    /** 错误一律用枚举，文案在 UI 层出（TDD §11.9：Composable 里不许有中文字面量） */
    val message: ErrorCode? = null,
    val roots: List<RootOption> = emptyList(),
    val activeRootKey: String = ROOT_INTERNAL,
    /**
     * 搜索栏是否展开。
     *
     * 必须放 ViewModel：放 UI 的 `remember` 里，转屏后开关丢了、`query` 还在，
     * 列表被过滤着却没有任何入口能清掉（S5 修复轮 #4）。
     */
    val searchOpen: Boolean = false,
    /** 目录内搜索词；空串 = 不在搜索（PRD FR-L8） */
    val query: String = "",
    /**
     * 当前这一层往上最近的那张封面（R3 反馈 #4）。
     *
     * 音频行自己没有图，用作品封面兜底——就是播放页显示的那张；
     * 根目录（crumbs.size == 1）为 null，否则整个 ASMR 下所有音频会共用根目录那张图。
     */
    val layerCoverUri: String? = null,
) {
    val canGoBack: Boolean get() = crumbs.size > 1
    val currentDocId: String? get() = crumbs.lastOrNull()?.docId
    val searching: Boolean get() = query.isNotBlank()

    /** 真正渲染的列表：搜索时是过滤结果，**播放全部仍作用于整层** */
    val visible: List<LocalEntry> get() = LocalSearch.filter(entries, query)

    /**
     * 开关搜索栏的状态迁移。
     *
     * **关闭时必须把 query 一起清掉**：只关栏不清词，界面会变成"没有搜索框、但列表还被过滤着"，
     * 用户没有任何入口能恢复（S5 修复轮 #4）。抽成纯函数是为了能单测这条规则。
     */
    fun withSearchOpen(open: Boolean): LocalUiState =
        copy(searchOpen = open, query = if (open) query else "")
}

/**
 * 这一行还需要补算元数据吗（R3 反馈 #4：封面也算一项）。
 *
 * 抽成纯函数是为了能单测：把封面漏进条件里，列表上就会永远只有字符占位。
 */
internal fun needsMeta(entry: LocalEntry): Boolean = when (entry.kind) {
    MediaKind.FOLDER -> entry.childCount == null || entry.totalSizeBytes == null || entry.coverUri == null
    MediaKind.AUDIO -> entry.durationMs == null || entry.coverUri == null
    MediaKind.IMAGE -> entry.coverUri == null
    else -> false
}

class LocalViewModel(private val container: AppContainer) : ViewModel() {

    private val library = container.localLibrary
    private val settings = container.settings

    private val _state = MutableStateFlow(LocalUiState())
    val state: StateFlow<LocalUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var metaJob: Job? = null
    private var openedUri: Uri? = null
    private var internalRoot: RootDir? = null
    private var sdRoot: RootDir? = null
    private var activeKey: String = ROOT_INTERNAL

    /** 当前这一层的指纹，回前台时用来判断要不要重建（PRD FR-L7） */
    private var loadedSignature: Long? = null

    /** 按可见顺序排队，避免整层音频一次性全去读时长（1000 个文件会跑几分钟） */
    private val pendingMeta = ArrayDeque<LocalEntry>()
    private val queuedIds = HashSet<String>()
    private val attemptedIds = HashSet<String>()

    /**
     * 已经补算好的条目，按 docId 存一份（R4 反馈 #4）。
     *
     * 为什么需要它：仓库的 children() 缓存的是**原始**条目（SAF 的 children
     * 结果里没有封面、没有时长），补算结果只活在 state 里。用户退出这层再进来，
     * state 被换成一模一样的原始条目——封面又空了，而 attemptedIds 说「算过了」，
     * 于是永远补不回来，看起来就是「封面时有时无」。
     * 现在每次加载都把这里的补算结果合并回条目上。
     */
    private val resolvedMeta = HashMap<String, LocalEntry>()

    init {
        viewModelScope.launch {
            combine(
                settings.root,
                settings.sdRoot,
                settings.activeLocalRoot,
            ) { internal, sd, active -> Triple(internal, sd, active) }
                .collect { (internal, sd, active) -> onRootsChanged(internal, sd, active) }
        }
    }

    /**
     * 两个根的授权状态 + 用户选的读取根一起看（PRD FR-L2）。
     *
     * 只有"当前根的 uri 变了"才重新打开目录树：DataStore 每次 emit 都会走到这里，
     * 无条件重开会让每次后台切回来都白刷一遍。
     */
    private fun onRootsChanged(internal: RootDir?, sd: RootDir?, storedKey: String) {
        internalRoot = internal
        sdRoot = sd
        val options = buildList {
            internal?.let { add(RootOption(ROOT_INTERNAL, it.name)) }
            sd?.let { add(RootOption(ROOT_SD, it.name)) }
        }
        // 选中的根被移除时退回另一个可用根，而不是卡在"未授权"；
        // 回落结果也落盘，避免下次启动又指向一个不存在的根。
        val effective = effectiveRootKey(
            current = storedKey,
            internalAvailable = internal != null,
            sdAvailable = sd != null,
        )
        if (effective != storedKey) {
            viewModelScope.launch { settings.setActiveLocalRoot(effective) }
        }
        activeKey = effective
        _state.update { it.copy(roots = options, activeRootKey = activeKey) }

        val target = if (activeKey == ROOT_SD) sd else internal

        when {
            target == null -> {
                openedUri = null
                library.close()
                resetLayer()
                _state.value = LocalUiState(
                    phase = LocalPhase.NO_PERMISSION,
                    roots = options,
                    activeRootKey = activeKey,
                )
            }

            target.uri != openedUri -> {
                openedUri = target.uri
                library.open(target.uri)
                resetLayer()
                loadRoot(storedName = target.name)
            }
        }
    }

    fun onRootPicked(uri: Uri) {
        viewModelScope.launch {
            val name = library.readRootName(uri).orEmpty()
            if (activeKey == ROOT_SD) settings.setSdRoot(uri, name) else settings.setRoot(uri, name)
        }
    }

    /** 内部存储授权失效：只清这一个根，SD 根还在就继续用 */
    fun onPermissionLost() {
        viewModelScope.launch {
            if (activeKey == ROOT_SD) settings.clearSdRoot() else settings.clearRoot()
        }
    }

    /** 在两个授权根之间切换（PRD FR-L2）。进度主键跟着根变，不串台 */
    fun switchRoot(key: String) {
        if (key == activeKey) return
        val target = if (key == ROOT_SD) sdRoot else internalRoot
        if (target == null) return
        activeKey = key
        viewModelScope.launch { settings.setActiveLocalRoot(key) }
        openedUri = target.uri
        library.open(target.uri)
        resetLayer()
        _state.update { it.copy(activeRootKey = key, query = "") }
        loadRoot(storedName = target.name)
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    /**
     * 当前这一层的图片，按**列表可见顺序**（自然序 + 搜索过滤后）。
     *
     * 查看器要 `content://`，而 [LocalEntry] 只有 `docId`——所以在这里拼好 `model` 再交出去。
     * 让 UI 层自己去 `library.documentUri()` 的话，就把 SAF 细节漏进了 Compose。
     */
    fun layerImages(): List<ImageRef> = _state.value.visible
        .asSequence()
        .filter { it.kind == MediaKind.IMAGE }
        .mapNotNull { entry ->
            library.documentUri(entry.docId)?.let { uri ->
                ImageRef(
                    title = entry.name,
                    model = uri.toString(),
                    downloadUrl = null,
                    sizeBytes = entry.sizeBytes,
                    key = entry.docId,
                )
            }
        }
        .toList()

    /**
     * 开关搜索栏。
     *
     * 关闭时**一定**把 query 一起清掉：只关栏不清词，用户会看到一个空搜索框都没有、
     * 但列表仍然被过滤的界面（转屏那个 bug 就是这么来的）。
     */
    fun setSearchOpen(open: Boolean) {
        _state.update { it.withSearchOpen(open) }
    }

    fun toggleSearch() = setSearchOpen(!_state.value.searchOpen)

    /**
     * 回到前台自动刷新（PRD FR-L7）。
     *
     * 只比指纹、不无脑重建：1000 项的目录每次切前台都重查一遍，体验比不刷新更差。
     */
    fun onForeground() {
        val snapshot = _state.value
        if (snapshot.phase == LocalPhase.NO_PERMISSION) return
        val docId = snapshot.currentDocId ?: return
        if (loadJob?.isActive == true) return
        viewModelScope.launch {
            val fresh = library.freshSignature(docId) ?: return@launch
            if (fresh != loadedSignature) refresh()
        }
    }

    fun refresh() {
        val current = _state.value.currentDocId ?: return
        val crumbs = _state.value.crumbs
        library.clearCaches()
        attemptedIds.clear()
        // 用户主动刷新 = 想看到最新的一切：补算结果也一起丢掉重来
        resolvedMeta.clear()
        startLoad { loadLayer(current, crumbs) }
    }

    fun openFolder(entry: LocalEntry) {
        if (entry.kind != MediaKind.FOLDER) return
        val crumbs = _state.value.crumbs
        startLoad { loadLayer(entry.docId, crumbs + Crumb(entry.docId, entry.name)) }
    }

    fun navigateTo(crumb: Crumb) {
        val crumbs = _state.value.crumbs
        val index = crumbs.indexOf(crumb)
        val target = CrumbTrail.to(crumbs, index) ?: return
        startLoad { loadLayer(target.last().docId, target) }
    }

    /** 返回上级；已在根目录返回 false，由系统处理 */
    fun goBack(): Boolean {
        val target = CrumbTrail.up(_state.value.crumbs) ?: return false
        startLoad { loadLayer(target.last().docId, target) }
        return true
    }

    /**
     * 只对**已经被界面渲染出来**的条目补算元数据。
     *
     * 早期实现是整层顺序扫描：1000 个音频就是 1000 次 MediaMetadataRetriever，
     * 每个 30–200ms，跑几分钟还全部显示 `--:--`。现在由行自己触发，滚到哪算到哪。
     */
    fun ensureMeta(entry: LocalEntry) {
        if (!needsMeta(entry)) return
        // 算过但依然为 null（例如超过上限、或读不出时长）的，本次会话不再重试，避免反复打 SAF
        if (entry.docId in attemptedIds) return
        if (!queuedIds.add(entry.docId)) return
        pendingMeta.addLast(entry)
        if (metaJob?.isActive != true) {
            metaJob = viewModelScope.launch { drainMeta() }
        }
    }

    private suspend fun drainMeta() {
        while (true) {
            val item = pendingMeta.removeFirstOrNull() ?: break
            queuedIds.remove(item.docId)
            attemptedIds.add(item.docId)
            when (item.kind) {
                MediaKind.FOLDER -> {
                    library.childCount(item.docId)?.let { count ->
                        updateEntry(item.docId) { it.copy(childCount = count) }
                    }
                    library.totalSize(item.docId)?.let { size ->
                        updateEntry(item.docId) { it.copy(totalSizeBytes = size) }
                    }
                    // 作品文件夹的封面 = 它自己里面那张图（R3 反馈 #4）
                    library.coverUri(item.docId)?.let { cover ->
                        updateEntry(item.docId) { it.copy(coverUri = cover) }
                    }
                }

                MediaKind.AUDIO -> {
                    library.durationMs(item.docId)?.let { duration ->
                        updateEntry(item.docId) { it.copy(durationMs = duration) }
                    }
                    // 音频行的封面三级回退（决定 019）：本层作品的图 → 音频内嵌图
                    val layerCover = _state.value.layerCoverUri
                    val cover = layerCover ?: library.documentUri(item.docId)?.let { uri ->
                        container.artworkStore.embeddedCoverUri(uri, item.docId)
                    }
                    if (cover != null) {
                        updateEntry(item.docId) { it.copy(coverUri = cover) }
                    }
                }

                // 文件夹里的图：缩略图就是它自己（R3 反馈 #4 末句）
                MediaKind.IMAGE -> library.documentUri(item.docId)?.toString()?.let { uri ->
                    updateEntry(item.docId) { it.copy(coverUri = uri) }
                }

                else -> Unit
            }
            // 补算完把这一行整份存下来，下次进这层直接合并（R4 反馈 #4）
            _state.value.entries.firstOrNull { it.docId == item.docId }?.let { resolvedMeta[it.docId] = it }
        }
    }

    private fun loadRoot(storedName: String) {
        startLoad {
            val rootId = library.rootDocumentId ?: return@startLoad
            val name = library.rootDisplayName()?.takeIf { it.isNotBlank() } ?: storedName
            loadLayer(rootId, listOf(Crumb(rootId, name)))
        }
    }

    /**
     * 进入 LOADING 时**保留 crumbs 与旧列表**：
     * 直接把状态清空会让面包屑跟着消失，进大目录时整屏闪一下（决定 005）。
     */
    private fun startLoad(block: suspend () -> Unit) {
        loadJob?.cancel()
        metaJob?.cancel()
        pendingMeta.clear()
        queuedIds.clear()
        // 每进一层都允许重试一次：上一版这里是会话级「永不重试」，
        // 一旦某次算漏（provider 忙、读时长失败），那一行就整局都不再有封面
        attemptedIds.clear()
        _state.update { it.copy(phase = LocalPhase.LOADING, message = null) }
        loadJob = viewModelScope.launch { block() }
    }

    /** 换根/授权变化时彻底清层：旧 docId 属于旧授权树，留着只会在新树里查不到 */
    private fun resetLayer() {
        loadJob?.cancel()
        metaJob?.cancel()
        pendingMeta.clear()
        queuedIds.clear()
        attemptedIds.clear()
        // 换根/授权变化后 docId 属于旧授权树，补算结果一起清掉
        resolvedMeta.clear()
        loadedSignature = null
        _state.update {
            it.copy(
                phase = LocalPhase.LOADING,
                crumbs = emptyList(),
                entries = emptyList(),
                layerCoverUri = null,
                query = "",
                message = null,
            )
        }
    }

    private suspend fun loadLayer(docId: String, crumbs: List<Crumb>) {
        val entries = try {
            // 合并上一次补算出来的封面/时长/项目数：仓库缓存给的是原始条目，
            // 不合并就会「退出去再进来封面没了」（R4 反馈 #4）
            library.children(docId).map { resolvedMeta[it.docId] ?: it }
        } catch (e: SecurityException) {
            library.close()
            // 只清当前根的授权：SD 卡拔了不该把内部存储也一起清掉
            if (activeKey == ROOT_SD) settings.clearSdRoot() else settings.clearRoot()
            _state.update {
                it.copy(
                    phase = LocalPhase.NO_PERMISSION,
                    crumbs = emptyList(),
                    entries = emptyList(),
                    layerCoverUri = null,
                    message = ErrorCode.PERMISSION_LOST,
                )
            }
            return
        } catch (e: Exception) {
            // 目录被删/被移走时，provider 可能直接抛异常而不是返回空列表
            val missing = !library.exists(docId)
            loadedSignature = null
            _state.update {
                it.copy(
                    phase = LocalPhase.EMPTY,
                    crumbs = crumbs,
                    entries = emptyList(),
                    layerCoverUri = null,
                    message = if (missing) ErrorCode.FOLDER_MISSING else ErrorCode.LOAD_FAILED,
                )
            }
            return
        }

        val visible = visibleEntries(entries)
        // 指纹取完整一层；必须与 freshSignature 共用 visibleSignature，否则 OTHER 文件会让两边永远不等（R15）
        loadedSignature = visibleSignature(entries)
        // 本层往上最近的一张封面：音频行没有自己的图时用它兜底（R3 反馈 #4）
        val layerCover = layerCoverOf(crumbs)
        if (visible.isEmpty()) {
            // 空目录 vs 目录被删/被移走：文案不同，不能都显示「这个文件夹是空的」
            val missing = !library.exists(docId)
            _state.update {
                it.copy(
                    phase = LocalPhase.EMPTY,
                    crumbs = crumbs,
                    entries = emptyList(),
                    layerCoverUri = layerCover,
                    message = if (missing) ErrorCode.FOLDER_MISSING else null,
                )
            }
            return
        }

        _state.update {
            it.copy(
                phase = LocalPhase.CONTENT,
                crumbs = crumbs,
                entries = sortEntries(visible),
                layerCoverUri = layerCover,
                message = null,
            )
        }
    }

    private fun updateEntry(docId: String, transform: (LocalEntry) -> LocalEntry) {
        _state.update { state ->
            state.copy(entries = state.entries.map { if (it.docId == docId) transform(it) else it })
        }
    }

    /** 点某一首：整层音频按自然序入队，从这条开始播 */
    fun playEntry(entry: LocalEntry) {
        if (entry.kind != MediaKind.AUDIO) return
        playLayer(from = entry)
    }

    /** 「播放全部」：整层音频入队，从第一条开始 */
    fun playAll() = playLayer(from = null)

    private fun playLayer(from: LocalEntry?) {
        val snapshot = _state.value
        val audios = snapshot.entries.filter { it.kind == MediaKind.AUDIO }
        if (audios.isEmpty()) return

        viewModelScope.launch {
            // 相对路径不含授权根：`音声/01.flac`，换机后依然能对上
            val dirPath = snapshot.crumbs.drop(1).map { it.name }
            val startEntry = from ?: audios.first()

            // 封面两级（decisions/008）：作品根目录的同名图 -> 当前曲的内嵌图
            val artwork = resolveArtwork(snapshot.crumbs, startEntry)

            val pairs = audios.mapNotNull { entry ->
                val uri = library.documentUri(entry.docId) ?: return@mapNotNull null
                val relPath = (dirPath + entry.name).joinToString("/")
                val item: MediaItem = MediaItemFactory.local(
                    docId = entry.docId,
                    uri = uri,
                    title = entry.name.substringBeforeLast('.'),
                    // 通知栏会把 artist 当歌手名。本地的中间目录（「音声」）不是歌手，
                    // 用作品目录名更像"专辑"，没有就留空，别硬塞一个目录名。
                    artist = dirPath.firstOrNull(),
                    // 根不同、路径可能相同：前缀用 activeKey，内部存储与 SD 卡不串台
                    progressKey = progressKeyOf(activeKey, relPath),
                    relativePath = relPath,
                    artworkUri = artwork,
                )
                entry.docId to item
            }
            if (pairs.isEmpty()) return@launch

            val startIndex = pairs.indexOfFirst { it.first == startEntry.docId }.coerceAtLeast(0)
            container.playback.play(pairs.map { it.second }, startIndex)

            // 字幕单独一个协程：不让解析阻塞起播
            val subtitles = snapshot.entries.filter { it.kind == MediaKind.SUBTITLE }
            if (subtitles.isNotEmpty()) {
                launch { loadLayerLyrics(audios, subtitles) }
            }
        }
    }

    /**
     * 本地字幕：整层一次性读进缓存（每条几十 KB）。
     *
     * 只读"这一层"的字幕——跨目录同名不算匹配，否则 `特典/01.mp3.lrc` 会串到主目录那首歌上。
     */
    private suspend fun loadLayerLyrics(audios: List<LocalEntry>, subtitles: List<LocalEntry>) {
        val byName = subtitles.associateBy { it.name }
        val names = subtitles.map { it.name }

        audios.forEach { audio ->
            val matched = LocalLyricMatch.pick(audio.name, names) ?: return@forEach
            val entry = byName[matched] ?: return@forEach
            val text = library.readText(entry.docId) ?: return@forEach
            container.lyrics.put(PlaybackIds.local(audio.docId), LyricParser.parse(entry.name, text))
        }
    }

    /**
     * 本地封面：作品根目录的同名图优先，其次才是当前曲的内嵌图。
     *
     * 顺序不能反——很多 flac 的内嵌图是低分辨率封面缩略图，
     * 而目录里那张 `RJxxxx.jpg` 才是能看清的主图。
     */
    private suspend fun resolveArtwork(crumbs: List<Crumb>, entry: LocalEntry): String? {
        layerCoverOf(crumbs)?.let { return it }
        val uri = library.documentUri(entry.docId) ?: return null
        return container.artworkStore.embeddedCoverUri(uri, entry.docId)
    }

    /**
     * 这一层往上最近的一张封面。
     *
     * 作品根是**面包屑的最后一层**，不是第 1 层（R2 反馈 #1）：取第 1 层拿到的是
     * 「一级目录」，整个 ASMR 下所有作品都会共用那一张图。多一层（作品/特典）时
     * 向内找不到再逐层往外回退，见 [artworkCandidates]；根目录返回 null。
     */
    private suspend fun layerCoverOf(crumbs: List<Crumb>): String? {
        artworkCandidates(crumbs.size).forEach { index ->
            library.coverUri(crumbs[index].docId)?.let { return it }
        }
        return null
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { LocalViewModel(container) }
        }
    }
}
