package com.localmusic.asmr.playback

import android.content.Intent
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.localmusic.asmr.AsmrApp
import com.localmusic.asmr.R
import com.localmusic.asmr.data.progress.ProgressRecord
import com.localmusic.asmr.data.progress.ProgressStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * 播放器宿主（TDD §8.4）。
 *
 * 播放器只活在这里，UI 通过 `MediaController` 连接——所以界面销毁、熄屏都不影响播放。
 * 进度写入的四个触发点也全挂在这个服务的生命周期上，见 [requestSave]。
 */
class PlaybackService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private lateinit var progressStore: ProgressStore

    @Volatile
    private var stopOnTaskRemoved: Boolean = true

    private var tickerJob: Job? = null
    private var lastSavedKey: String? = null
    private var lastSavedAt: Long = 0L

    /** 每首的时长缓存：切歌后 `player.duration` 已经是新曲的，旧曲只能从这里取（S5 修复轮 #2） */
    private val durations = DurationCache()

    private val progressListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) requestSave()                 // 暂停时落盘
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // 走到 READY 说明时长已经可信，先记下来；后面自动切歌时才有得查
            if (playbackState == Player.STATE_READY) rememberDuration()
            if (playbackState == Player.STATE_ENDED) requestSave(force = true)
        }

        /**
         * 两个必须处理的时刻：
         * - 拖动进度后要立刻落盘，否则"拖到 30:00 再退 App"，记录还是拖动前的位置；
         * - 自动切歌时 `currentMediaItem` 已经是**新**那一首，直接存会记成新曲的 0 秒，
         *   旧的最后一分钟只剩 15 秒 ticker 兜底，这里用 `oldPosition` 补上。
         */
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            when (reason) {
                Player.DISCONTINUITY_REASON_SEEK -> requestSave(force = true)

                Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> {
                    val item = oldPosition.mediaItem ?: return
                    val key = MediaItemFactory.progressKeyOf(item) ?: return
                    val now = SystemClock.elapsedRealtime()
                    if (key == lastSavedKey && now - lastSavedAt < DEBOUNCE_MS) return
                    lastSavedKey = key
                    lastSavedAt = now
                    scope.launch { runCatching { saveItem(item, oldPosition.positionMs) } }
                }

                else -> Unit
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val container = (application as AsmrApp).container
        progressStore = container.progressStore

        val built = PlaybackGraph.build(this)
        built.addListener(progressListener)
        player = built

        session = MediaSession.Builder(this, built)
            // 通知栏/锁屏封面走我们自己的 OkHttp，否则镜像与 UA 对它不生效（decisions/008）
            .setBitmapLoader(OkHttpBitmapLoader(container.remote.okHttpClient))
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.notif_channel_playback)
                .build()
                .apply { setSmallIcon(R.drawable.ic_stat_playback) }
        )

        scope.launch {
            container.settings.stopOnTaskRemoved.collect { stopOnTaskRemoved = it }
        }
        startTicker()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (stopOnTaskRemoved) {
            requestSave(force = true)
            stopSelf()
            return
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        // 销毁前必须同步落盘：异步写很可能来不及，最后一秒的位置就丢了。
        // ProgressStore 的串行化整段在 IO 上，这里只等 IO，不会和主线程续体互等（R15）。
        runBlocking { runCatching { saveCurrent() } }
        session?.release()
        session = null
        player?.release()
        player = null
        scope.cancel()
        super.onDestroy()
    }

    /** 每 15 秒落一次；强杀最多丢一个周期（PRD G3 允许 ±15 秒） */
    private fun startTicker() {
        tickerJob = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (player?.isPlaying == true) requestSave(force = true)
            }
        }
    }

    /**
     * 防抖：同一首 1.5 秒内重复触发只写最后一次。
     * DataStore 每次写都是一次文件事务，不能跟着回调频率走（TDD §8.7）。
     */
    private fun requestSave(force: Boolean = false) {
        val key = player?.currentMediaItem?.let(MediaItemFactory::progressKeyOf) ?: return
        val now = SystemClock.elapsedRealtime()
        if (!force && key == lastSavedKey && now - lastSavedAt < DEBOUNCE_MS) return
        lastSavedKey = key
        lastSavedAt = now
        scope.launch { runCatching { saveCurrent() } }
    }

    private fun rememberDuration() {
        val p = player ?: return
        val key = p.currentMediaItem?.let(MediaItemFactory::progressKeyOf) ?: return
        durations.remember(key, p.duration)
    }

    private suspend fun saveCurrent() {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        val key = MediaItemFactory.progressKeyOf(item) ?: return
        val duration = p.duration
        durations.remember(key, duration)
        saveItem(item, p.currentPosition, duration)
    }

    /**
     * @param knownDuration 调用方已经知道的时长；自动切歌时传不进来（`PositionInfo` 没有），
     *        这时走 [durations] 缓存，**不能**读 `player.duration`——那已经是新曲的长度了
     */
    private suspend fun saveItem(item: MediaItem, positionMs: Long, knownDuration: Long = 0L) {
        val key = MediaItemFactory.progressKeyOf(item) ?: return
        val duration = knownDuration.takeIf { it > 0L } ?: durations.get(key) ?: 0L
        progressStore.save(
            ProgressRecord(
                mediaId = key,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = if (duration > 0L) duration else 0L,
                updatedAt = System.currentTimeMillis(),
                title = item.mediaMetadata.title?.toString().orEmpty(),
            )
        )
    }

    private companion object {
        const val CHANNEL_ID = "playback"
        const val TICK_MS = 15_000L
        const val DEBOUNCE_MS = 1_500L
    }
}
