package com.localmusic.asmr.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.localmusic.asmr.data.progress.ProgressStore
import com.localmusic.asmr.data.progress.ResumeRules
import com.localmusic.asmr.data.remote.RemoteLyricsLoader
import com.localmusic.asmr.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI 与播放器之间唯一的通道（TDD §8.5）。
 *
 * UI **不持有 ExoPlayer**：所有操作走 `MediaController`，状态由 [state] 单向流出。
 * 播放器本身活在 `PlaybackService` 里，所以界面全关也照样播。
 *
 * 连接会断：划掉任务（默认设置）→ 服务 `stopSelf` → session release → controller 断开，
 * 而进程还活着。所以必须处理 `onDisconnected`，否则重开 App 后 `controller` 字段非空却已失效，
 * 表现为"点歌没反应"甚至崩在点击那一下。
 */
class PlaybackConnection(
    context: Context,
    private val progressStore: ProgressStore,
    private val settings: SettingsStore,
    /** 队列快照：进程被杀之后靠它把迷你条和上次那一首找回来（R4 反馈 #5） */
    private val snapshots: QueueSnapshotStore,
    /**
     * 在线字幕装载（R11）。
     *
     * 放在播放器这一层，是因为**字幕不能跟着页面生死**：
     * 重启后详情页不存在，队列是从快照装回来的，只有这里还知道"当前在放哪个作品"。
     */
    private val remoteLyrics: RemoteLyricsLoader,
) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    val sleepTimer: SleepTimer = SleepTimer(scope)

    private var controller: MediaController? = null
    private var connecting = false

    /** 未连接时用户已经点了播放：连上后立刻补一次，避免"点了没反应" */
    private var pendingAction: (() -> Unit)? = null

    /** 「播完当前曲停止」的看守（只在开启期间挂在 controller 上） */
    private var sleepWatchListener: Player.Listener? = null

    /** 每首最近一次的已知时长：`PositionInfo` 不带时长，判"播完"要靠它 */
    private val durations = DurationCache()

    /** mediaId -> 这条音轨的全部候选地址（第一级已经在 MediaItem 里） */
    private var fallbacks: Map<String, List<String>> = emptyMap()

    /** mediaId -> 已经试到第几个候选 */
    private val fallbackIndex = mutableMapOf<String, Int>()

    /** 本次会话里候选已全部耗尽的曲目：用来防止"整队都坏"时无限跳下一首 */
    private val exhausted = mutableSetOf<String>()

    /** 已经为哪一条问过字幕：同一首不重复请求，换曲才重来（R11） */
    private var lyricsAskedFor: String? = null

    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(controller: MediaController) {
            controller.removeListener(playerListener)
            stopSleepWatch()
            this@PlaybackConnection.controller = null
            pendingAction = null
            // 队列随服务一起消失，UI 回到"没有播放内容"
            _state.value = PlayerUiState()
            // 下次连上会重新恢复队列，字幕也要重新问一次
            lyricsAskedFor = null
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncState()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                // 队列播完：看守没有"下一首"可等了，直接收摊
                stopSleepWatch()
                _state.update { it.copy(sleepAfterCurrent = false) }
            }
        }

        /**
         * 候选地址降级。
         *
         * 不给 `onPlayerError` 时，CDN 挂了的表现是"按钮点亮但没声音"——
         * 用户完全不知道发生了什么，这是最糟的一种失败。
         */
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val c = controller ?: return
            val mediaId = c.currentMediaItem?.mediaId ?: return
            val urls = fallbacks[mediaId].orEmpty()
            val tried = fallbackIndex[mediaId] ?: 0
            val next = tried + 1

            if (next < urls.size) {
                Log.w(TAG, "候选 ${tried + 1}/${urls.size} 失败（${error.errorCodeName}），换第 ${next + 1} 级")
                fallbackIndex[mediaId] = next
                val position = c.currentPosition.coerceAtLeast(0L)
                val current = c.currentMediaItem
                if (current != null) {
                    val replaced = current.buildUpon().setUri(urls[next]).build()
                    val index = c.currentMediaItemIndex
                    c.replaceMediaItem(index, replaced)
                    c.seekTo(position)
                    c.prepare()
                    c.play()
                }
            } else {
                // PRD FR-P11：全部失败则提示**并跳过**，不是停在这里等用户手动点下一首
                Log.w(TAG, "候选全部失败（${error.errorCodeName}），跳过 $mediaId")
                exhausted += mediaId
                _state.update { it.copy(failedMediaId = mediaId) }
                skipToNextPlayable()
            }
        }
    }

    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val future = MediaController.Builder(appContext, token)
            .setListener(controllerListener)
            .buildAsync()

        future.addListener({
            connecting = false
            controller = runCatching { future.get() }.getOrNull()?.also {
                it.addListener(playerListener)
            }
            if (controller == null) return@addListener

            scope.launch {
                controller?.repeatMode = settings.repeatMode.first()
                // 先看有没有上次的队列：进程被杀后服务是全新的、队列是空的，
                // 不恢复的话界面就是「一打开什么都没有」（R4 反馈 #5）
                restoreFromSnapshot()
                syncState()
            }
            startSnapshotTicker()
            pendingAction?.invoke()
            pendingAction = null
        }, ContextCompat.getMainExecutor(appContext))
    }

    /**
     * 把上次的队列装回播放器（R4 反馈 #5）。
     *
     * 三条纪律：
     * - **只在播放器队列为空时恢复**（见 [shouldRestore]）：服务还活着、队列还热着的时候
     *   绝不覆盖，否则用户正在听的东西会被换掉；
     * - **只装不播**：setMediaItems 之后不 prepare、不 play。一开 App 就出声是惊吓；
     *   用户按下播放键时 ExoPlayer 自己会 prepare；
     * - **失败就当没快照**：地址过期、本地授权被撤销都走这条路，界面回到「还没有播放内容」。
     */
    private suspend fun restoreFromSnapshot() {
        val c = controller ?: return
        val snapshot = snapshots.load()
        if (!shouldRestore(c.mediaItemCount, snapshot) || snapshot == null) return

        val items = snapshot.items.mapNotNull { saved ->
            // uri 为空时拿候选链第一条兜底：有些来源（在线签名地址）在恢复那一刻
            // 主地址已经空了，但候选链还在，留一条总比整队丢掉好（R4 反馈 #5）
            val item = if (saved.uri.isBlank()) {
                saved.copy(uri = saved.candidates.firstOrNull().orEmpty())
            } else {
                saved
            }
            if (item.mediaId.isBlank() || item.uri.isBlank()) {
                null
            } else {
                runCatching { MediaItemFactory.restore(item) }.getOrNull()
            }
        }
        if (items.isEmpty()) {
            Log.w(TAG, "快照里有 ${snapshot.items.size} 条，但都缺地址，按没有快照处理")
            snapshots.clear()
            return
        }

        // 候选链一起恢复：在线音频的签名地址隔一段时间会过期，
        // 没有候选的话恢复出来的队列比原来的更脆（报错就停，不能降级换线）
        val restoredIds = items.map { item -> item.mediaId }.toSet()
        fallbacks = snapshot.items
            .filter { it.candidates.isNotEmpty() && it.mediaId in restoredIds }
            .associate { it.mediaId to it.candidates }
        fallbackIndex.clear()
        exhausted.clear()

        val index = restoreIndex(snapshot.index, items.size)
        Log.i(TAG, "恢复上次的队列：${items.size} 条，第 ${index + 1} 条，位置 ${snapshot.positionMs}ms")
        c.setMediaItems(items, index, snapshot.positionMs.coerceAtLeast(0L))
        // 等控制器把队列真正装进去再往下走：MediaController 的命令是异步的，
        // 紧接着 syncState() 去读很可能还是「0 条」，界面就一直空着——
        // 因为恢复后我们既不 prepare 也不 play，播放器不会再发事件把界面救回来。
        // （R4 真机：日志里「恢复上次的队列」已经打出来了，底部却没有迷你条。）
        var waited = 0
        while (c.mediaItemCount <= 0 && waited <= RESTORE_WAIT_MS) {
            kotlinx.coroutines.delay(30)
            waited += 30
        }
        if (waited > 0) Log.i(TAG, "恢复队列等控制器落地用了 ${waited}ms")
    }

    /**
     * 每 5 秒把「播到哪一秒」写一次盘。
     *
     * 只在播放器事件里写不够：切歌、暂停这些事件稀疏，用户听一半直接划掉 App，
     * 盘上的位置还停在几十秒前。5 秒的误差对「接着听」没有影响。
     */
    private fun startSnapshotTicker() {
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(SNAPSHOT_TICK_MS)
                val c = controller ?: continue
                if (c.mediaItemCount > 0) persistQueue(c, withItems = false)
            }
        }
    }

    /**
     * 显式起播：整层入队，从 [startIndex] 开始。
     *
     * 只有这条路径会检查进度并给出恢复建议——自动切歌不查（decision 007），
     * 否则睡前连续听 40 分钟的作品会被反复打断。
     */
    fun play(
        items: List<MediaItem>,
        startIndex: Int,
        fallbackUrls: Map<String, List<String>> = emptyMap(),
    ) {
        if (items.isEmpty()) return
        runWhenConnected {
            val c = controller ?: return@runWhenConnected
            exhausted.clear()
            fallbackIndex.clear()
            // 新队列：字幕要按新的一批重新问（旧的已缓存的会自己跳过）
            lyricsAskedFor = null

            // 断流开关（仅 debuggable 包）：把第 1 级换成必然失败的地址，
            // 用来真机验证候选链降级；release 上 enabled() 恒为 false
            val breakFirst = DebugStream.enabled(appContext)
            fallbacks = if (breakFirst) {
                fallbackUrls.mapValues { (_, urls) -> listOf(DebugStream.BROKEN_URL) + urls }
            } else {
                fallbackUrls
            }
            val effectiveItems = if (breakFirst) {
                items.map { it.buildUpon().setUri(DebugStream.BROKEN_URL).build() }
            } else {
                items
            }

            Log.i(TAG, "起播 ${effectiveItems.size} 条，起点 $startIndex，断流开关=$breakFirst")
            c.setMediaItems(effectiveItems, startIndex.coerceIn(0, items.lastIndex), 0L)
            c.prepare()
            c.play()
            _state.update { it.copy(resumeSuggestion = null, failedMediaId = null) }

            val key = items.getOrNull(startIndex)?.let(MediaItemFactory::progressKeyOf) ?: return@runWhenConnected
            scope.launch {
                val record = progressStore.get(key)
                if (ResumeRules.shouldSuggest(record) && record != null) {
                    _state.update {
                        it.copy(
                            resumeSuggestion = ResumeSuggestion(
                                mediaId = record.mediaId,
                                positionMs = record.positionMs,
                                durationMs = record.durationMs,
                            )
                        )
                    }
                }
            }
        }
    }

    fun acceptResume() {
        val suggestion = _state.value.resumeSuggestion ?: return
        controller?.seekTo(suggestion.positionMs)
        _state.update { it.copy(resumeSuggestion = null) }
    }

    fun dismissResume() {
        _state.update { it.copy(resumeSuggestion = null) }
    }

    /** UI 消费完「全部候选都播不了」的提示后调用，避免重复弹 */
    fun clearPlaybackError() {
        _state.update { it.copy(failedMediaId = null) }
    }

    /**
     * 候选耗尽后跳到下一首（PRD FR-P11）。
     *
     * 三个必须挡住的死循环：
     * - 单曲循环：`hasNextMediaItem()` 恒为 true，跳过去还是同一首；
     * - 队列只有一条；
     * - 整队都坏：每条都在 [exhausted] 里，跳一圈又回来。
     * 任一命中就停下来，让 UI 的提示条把话说清楚。
     */
    private fun skipToNextPlayable() {
        val c = controller ?: return
        if (c.mediaItemCount <= 1 || c.repeatMode == Player.REPEAT_MODE_ONE) {
            runCatching { c.pause() }
            return
        }
        val nextIndex = c.currentMediaItemIndex + 1
        val wrapped = nextIndex >= c.mediaItemCount
        if (wrapped && c.repeatMode != Player.REPEAT_MODE_ALL) {
            runCatching { c.pause() }
            return
        }
        val target = if (wrapped) 0 else nextIndex
        if (c.getMediaItemAt(target).mediaId in exhausted) {
            runCatching { c.pause() }
            return
        }
        c.seekToDefaultPosition(target)
        c.play()
    }

    fun togglePlayPause() {
        runWhenConnected {
            val c = controller ?: return@runWhenConnected
            if (c.isPlaying) c.pause() else c.play()
        }
    }

    /** 队列面板：跳到第 [index] 条（PRD FR-P4） */
    fun playAt(index: Int) = runWhenConnected {
        val c = controller ?: return@runWhenConnected
        if (index !in 0 until c.mediaItemCount) return@runWhenConnected
        c.seekToDefaultPosition(index)
        c.play()
    }

    /** 队列面板：移除第 [index] 条；正在播的那条被移除时播放器自己会切到相邻曲目 */
    fun removeAt(index: Int) = runWhenConnected {
        val c = controller ?: return@runWhenConnected
        if (index !in 0 until c.mediaItemCount) return@runWhenConnected
        val last = c.mediaItemCount == 1
        c.removeMediaItem(index)
        // 删空就清快照，不然下次启动会把刚删掉的歌「复活」（R4 反馈 #5）
        if (last) snapshots.clear()
    }

    fun next() = runWhenConnected { controller?.seekToNextMediaItem() }

    fun previous() = runWhenConnected { controller?.seekToPreviousMediaItem() }

    fun seekTo(positionMs: Long) = runWhenConnected { controller?.seekTo(positionMs) }

    fun currentPositionMs(): Long = controller?.currentPosition ?: 0L

    /** 顺序 → 列表循环 → 单曲循环 → 顺序 */
    fun cycleRepeatMode() = runWhenConnected {
        val c = controller ?: return@runWhenConnected
        val next = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        c.repeatMode = next
        scope.launch { settings.setRepeatMode(next) }
    }

    fun startSleepTimer(minutes: Int) {
        // 两种模式互斥：选了分钟数就要摘掉「播完当前曲」的看守，
        // 否则曲末仍会被旧监听暂停并回退 2 秒（R15 回归）。
        stopSleepWatch()
        _state.update { it.copy(sleepAfterCurrent = false) }
        sleepTimer.startMinutes(
            minutes = minutes,
            fade = { volume -> controller?.volume = volume.coerceIn(0f, 1f) },
            onFinish = {
                controller?.pause()
                controller?.volume = 1f
            },
        )
    }

    /**
     * 播完当前曲停止（PRD FR-P7 第二种模式）。
     *
     * 判据是 `onPositionDiscontinuity(AUTO_TRANSITION)` + "旧位置已到结尾附近"：
     * - 自动切下一首、单曲循环从头再来，两种情况 `oldPosition` 都在 duration 附近 → 停；
     * - **用户手动点「下一首」**时位置在曲中 → 不停（S5 修复轮：上一版用"位置回绕"判，
     *   往回拖进度条超过 1.5 秒就误判成播完，睡前倒回去重听一段会被直接暂停）；
     * - 往回拖是 SEEK，不是 AUTO_TRANSITION，从根上不会再触发。
     */
    fun startSleepAfterCurrent() {
        sleepTimer.cancel()
        _state.update { it.copy(sleepAfterCurrent = true) }
        stopSleepWatch()

        val listener = object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                val oldKey = oldPosition.mediaItem?.let(MediaItemFactory::progressKeyOf)
                val finished = SleepAfterCurrentRule.isFinished(
                    autoTransition = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION,
                    oldPositionMs = oldPosition.positionMs,
                    oldDurationMs = oldKey?.let { durations.get(it) },
                )
                if (finished) {
                    finishSleepAfterCurrent(oldPosition.mediaItemIndex, oldPosition.positionMs)
                }
            }
        }
        sleepWatchListener = listener
        runWhenConnected {
            // 等连接这段时间里用户可能已经取消了：只有"当前看守还是这一个"才挂上去，
            // 否则取消后仍会被迟到的一次 addListener 补上，下一首播完莫名暂停
            if (sleepWatchListener === listener) controller?.addListener(listener)
        }
    }

    /**
     * 停止并**回到刚播完那首的结尾**。
     *
     * 只 `pause()` 的话，ExoPlayer 在 AUTO_TRANSITION 里已经把当前项换成下一首了，
     * 用户看到的是「下一首 0:00 暂停」——观感上像"还是自动切了，只是没放出来"。
     * 所以停完再 seek 回 finishedIndex：
     * - 单曲循环时索引相同，行为是回到结尾而不是 0:00；
     * - 列表循环末曲回绕到 0 时索引不同，seek 回末曲；
     * - 先摘看守再 seek：下面这次 seek 会产生 SEEK 型 discontinuity，不能被再次判定。
     *
     * **落点要留 2 秒余量，不能正好 seek 到 duration**：
     * 实测 seek 到 (index, duration) 之后过一会儿，ExoPlayer 会把它当"本曲已结束"再自动切到下一首
     * （于是又变成下一首 0:00 暂停）。落在 duration-2s 就稳定停在结尾附近。
     */
    private fun finishSleepAfterCurrent(finishedIndex: Int, finishedPositionMs: Long) {
        val c = controller
        stopSleepWatch()
        c?.pause()
        if (c != null && finishedPositionMs > 0L) {
            c.seekTo(finishedIndex, (finishedPositionMs - SLEEP_STOP_BEFORE_END_MS).coerceAtLeast(0L))
        }
        _state.update { it.copy(sleepAfterCurrent = false) }
    }

    /** 摘掉看守：换歌、取消定时、断开连接都要走这里，否则监听会越积越多 */
    private fun stopSleepWatch() {
        sleepWatchListener?.let { controller?.removeListener(it) }
        sleepWatchListener = null
    }

    fun cancelSleepTimer() {
        sleepTimer.cancel()
        stopSleepWatch()
        _state.update { it.copy(sleepAfterCurrent = false) }
    }

    private inline fun runWhenConnected(crossinline block: () -> Unit) {
        if (controller != null) {
            block()
            return
        }
        pendingAction = { block() }
        connect()
    }

    private fun syncState() {
        val c = controller ?: return
        val metadata = c.mediaMetadata

        // 换曲后，上一条恢复建议就失效了：它记的是上一首的位置，
        // 而 seek 是按当前曲目的进度条算的，点「继续」会把新曲拖到越界位置。
        val currentKey = c.currentMediaItem?.let(MediaItemFactory::progressKeyOf)
        // 时长按曲目缓存：切歌那一刻 `c.duration` 已经是新曲的，"播完当前曲停止"要靠旧值
        if (currentKey != null) durations.remember(currentKey, c.duration)
        val suggestion = _state.value.resumeSuggestion
        // currentKey 为 null 时**不能**判定为过期：`setMediaItems` 之后的一小段时间里
        // currentMediaItem 可能还是空的，按"不相等"处理会把刚设好的建议立刻清掉。
        val staleSuggestion = suggestion != null && currentKey != null && suggestion.mediaId != currentKey

        // 队列快照：条数通常几十条，每次事件重建的成本远低于"UI 自建副本后与播放器对不上"
        val queue = if (c.mediaItemCount <= 0) {
            emptyList()
        } else {
            (0 until c.mediaItemCount).map { index ->
                val item = c.getMediaItemAt(index)
                QueueItem(
                    mediaId = item.mediaId,
                    title = item.mediaMetadata.title?.toString().orEmpty(),
                    artist = item.mediaMetadata.artist?.toString().orEmpty(),
                )
            }
        }

        persistQueue(c, withItems = true)

        _state.update {
            it.copy(
                mediaId = c.currentMediaItem?.mediaId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                // 本地与在线走同一条路：能不能显示封面只取决于 MediaItem 有没有 artworkUri
                artworkUri = metadata.artworkUri?.toString(),
                isPlaying = c.isPlaying,
                isBuffering = c.playbackState == Player.STATE_BUFFERING,
                // 恢复出来的队列没 prepare 过，c.duration 是 TIME_UNSET；
                // 退一步用快照里存进 metadata 的时长，否则迷你条显示「0:11 / 0:00」
                durationMs = c.duration.takeIf { d -> d > 0L }
                    ?: metadata.durationMs?.takeIf { d -> d > 0L }
                    ?: 0L,
                repeatMode = c.repeatMode,
                hasQueue = c.mediaItemCount > 0,
                queue = queue,
                queueIndex = c.currentMediaItemIndex,
                resumeSuggestion = if (staleSuggestion) null else it.resumeSuggestion,
            )
        }

        loadLyricsIfNeeded(c)
    }

    /**
     * 当前这一条是在线音轨、而我们手上还没有它的词 → 补一次（R11）。
     *
     * 起播时字幕是详情页整层预取的（`DetailViewModel.loadLayerLyrics`），
     * 但「划掉任务重进 App → 点迷你条接着听」这条路上详情页不存在，
     * 队列是从快照装回来的，没有任何人再去取字幕 → 播放页永远显示「暂无歌词」，
     * 而音频正常（用户 2026-11-06 反馈）。
     *
     * 补的时候**顺手把同一作品在队列里的其他条目一起补**：
     * 自动切歌不必再等一次网络，否则第 2 首开头几十秒是空的。
     */
    private fun loadLyricsIfNeeded(c: MediaController) {
        val current = c.currentMediaItem ?: return
        val mediaId = current.mediaId
        if (mediaId == lyricsAskedFor) return
        val workId = workIdOf(current) ?: return   // 本地条目走本地那一套，这里只管在线
        lyricsAskedFor = mediaId

        val hashes = (0 until c.mediaItemCount).mapNotNull { index ->
            val item = c.getMediaItemAt(index)
            PlaybackIds.hashOf(item.mediaId)?.takeIf { workIdOf(item) == workId }
        }
        if (hashes.isEmpty()) return
        Log.i(TAG, "为 work=$workId 装载字幕（队列里 ${hashes.size} 条）")
        scope.launch {
            runCatching { remoteLyrics.load(workId, hashes) }
                .onSuccess { count -> Log.i(TAG, "work=$workId 字幕补齐 $count 条") }
                .onFailure { Log.w(TAG, "work=$workId 字幕装载失败（不影响播放）", it) }
        }
    }

    /**
     * 这条 MediaItem 属于哪个作品。
     *
     * 先看 extras（新快照，准确）；老快照没这个字段，退回从
     * `asmr:{workId}/{fileId}` 的第一段反解（TDD §5.2 实测过 hash 就是这个形状）。
     */
    private fun workIdOf(item: MediaItem): Long? {
        val saved = item.mediaMetadata.extras?.getLong(MediaItemFactory.EXTRA_WORK_ID, 0L) ?: 0L
        if (saved > 0L) return saved
        return PlaybackIds.workIdOf(PlaybackIds.hashOf(item.mediaId))
    }

    /**
     * 把当前队列写进快照。
     *
     * @param withItems false 时**只更新位置**（5 秒一次的心跳），列表沿用盘上那份：
     *   每 5 秒重建一遍几十条没必要，而且队列只在事件里变，事件里已经用 true 写过一次了。
     */
    @Suppress("UnstableApiUsage")
    private fun persistQueue(c: MediaController, withItems: Boolean) {
        // **不能**在这里因为"此刻 0 条"就清快照：启动/恢复的那几百毫秒里控制器还没落地，
        // 队列本来就是 0 条，清了就等于把刚写好的快照抹掉（R4 真机：重开 App 恢复成空）。
        // 真正的"删空"由 [removeAt] 负责。
        if (c.mediaItemCount <= 0) return
        val items = if (withItems) {
            (0 until c.mediaItemCount).map { index ->
                val item = c.getMediaItemAt(index)
                val metadata = item.mediaMetadata
                SnapshotItem(
                    mediaId = item.mediaId,
                    // 地址有三级兜底。**实测**：MediaItem.Builder.setUri(...) 之后
                    // requestMetadata.mediaUri 仍然是 null（本地 SAF 与在线地址都一样），
                    // 只有 localConfiguration.uri 有值——它是 media3 标了 Unstable 的 API，
                    // 但这是目前唯一拿得到播放地址的地方（R4 真机日志：
                    // 「快照里有 7 条，但都缺地址，按没有快照处理」）。
                    // 再兜一层候选链，最后才认空——空条目在恢复时会被丢掉。
                    uri = item.localConfiguration?.uri?.toString()?.takeIf { it.isNotBlank() }
                        ?: item.requestMetadata.mediaUri?.toString()?.takeIf { it.isNotBlank() }
                        ?: fallbacks[item.mediaId]?.firstOrNull().orEmpty(),
                    title = metadata.title?.toString().orEmpty(),
                    artist = metadata.artist?.toString().orEmpty(),
                    artworkUri = metadata.artworkUri?.toString(),
                    progressKey = MediaItemFactory.progressKeyOf(item),
                    relPath = metadata.extras?.getString(MediaItemFactory.EXTRA_REL_PATH),
                    // MediaMetadata.durationMs 是 LONG_UNSET(-1) 或 0 都算"不知道"，
                    // 我们自己建条目时从不填它，所以当前曲目的时长只能问播放器
                    // （c.duration 在没 prepare 时是 TIME_UNSET 负数，一并被 takeIf 挡掉）
                    durationMs = metadata.durationMs?.takeIf { it > 0L }
                        ?: c.duration.takeIf { index == c.currentMediaItemIndex && it > 0L }
                        ?: 0L,
                    candidates = fallbacks[item.mediaId].orEmpty(),
                    // 作品 id 随快照落盘：重启后靠它重新配字幕（R11）
                    workId = metadata.extras?.getLong(MediaItemFactory.EXTRA_WORK_ID, 0L) ?: 0L,
                )
            }
        } else {
            snapshots.load()?.items.orEmpty()
        }
        if (items.isEmpty()) return
        snapshots.save(
            QueueSnapshot(
                items = items,
                index = c.currentMediaItemIndex,
                positionMs = c.currentPosition.coerceAtLeast(0L),
            )
        )
    }

    private companion object {
        const val TAG = "Playback"

        /** 睡眠停止后回落到本曲结尾时留的余量，见 [finishSleepAfterCurrent] */
        const val SLEEP_STOP_BEFORE_END_MS = 2_000L

        /** 队列位置落盘的心跳间隔（R4 反馈 #5） */
        const val SNAPSHOT_TICK_MS = 5_000L

        /** 恢复队列后等控制器落地的最长时间（命令异步，见 [restoreFromSnapshot]） */
        const val RESTORE_WAIT_MS = 900L
    }
}
