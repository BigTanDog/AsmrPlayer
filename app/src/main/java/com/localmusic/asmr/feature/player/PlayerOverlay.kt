package com.localmusic.asmr.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.Composable
import com.localmusic.asmr.core.lyric.LyricLine
import com.localmusic.asmr.playback.PlaybackConnection
import com.localmusic.asmr.playback.PlayerUiState
import com.localmusic.asmr.ui.common.PlayerExpandAnchors

/**
 * 播放页整块叠层（R17）：背景揭示 + 飞行封面 + 手势（[PlayerExpandHost]）里装 [PlayerScreen]。
 *
 * 从 `ShellScreen` 拆出来的：首页骨架只负责"什么时候显示"，播放页内部那些
 * 走带 / 睡眠 / 队列 / seek 的回调在这里一次绑到 [PlaybackConnection] 上，
 * 免得调用方每加一个功能就多传一个 lambda（也让 ShellScreen 守住单文件体积上限）。
 */
@Composable
fun PlayerOverlay(
    progress: Animatable<Float, AnimationVector1D>,
    anchors: PlayerExpandAnchors,
    state: PlayerUiState,
    positionMs: Long,
    sleepActiveUntil: Long?,
    lyrics: List<LyricLine>,
    initialPage: Int,
    playback: PlaybackConnection,
    onCollapse: () -> Unit,
    /** 手势闸门（展开且没在收起）：收起途中不再接下滑，避免打断收尾（坑 52） */
    canDrag: () -> Boolean,
    /** 点标题打开作品详情（R20）；null = 本地曲目，标题不可点 */
    onOpenDetail: (() -> Unit)? = null,
) {
    PlayerExpandHost(
        progress = progress,
        anchors = anchors,
        artworkUri = state.artworkUri,
        onCollapse = onCollapse,
        expanded = canDrag,
    ) { coverDrag ->
        PlayerScreen(
            state = state,
            positionMs = positionMs,
            sleepActiveUntil = sleepActiveUntil,
            sleepAfterCurrent = state.sleepAfterCurrent,
            lyrics = lyrics,
            initialPage = initialPage,
            expandAnchors = anchors,
            expandProgress = { progress.value },
            coverDrag = coverDrag,
            onClose = onCollapse,
            onOpenDetail = onOpenDetail,
            onToggle = playback::togglePlayPause,
            onPrev = playback::previous,
            onNext = playback::next,
            onSeek = playback::seekTo,
            onCycleRepeat = playback::cycleRepeatMode,
            onAcceptResume = playback::acceptResume,
            onDismissResume = playback::dismissResume,
            onSleepTimer = { minutes ->
                if (minutes <= 0) playback.cancelSleepTimer() else playback.startSleepTimer(minutes)
            },
            onSleepAfterCurrent = {
                if (state.sleepAfterCurrent) {
                    playback.cancelSleepTimer()
                } else {
                    playback.startSleepAfterCurrent()
                }
            },
            onPlayAt = playback::playAt,
            onRemoveAt = playback::removeAt,
        )
    }
}
