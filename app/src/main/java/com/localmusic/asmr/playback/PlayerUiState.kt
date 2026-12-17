package com.localmusic.asmr.playback

/**
 * 队列面板的一行（PRD FR-P4）。
 *
 * **只从 `MediaController` 读**、不维护副本——UI 自建队列与播放器状态必然分叉（TDD §11.7）。
 */
data class QueueItem(
    val mediaId: String,
    val title: String,
    val artist: String,
)

/** 「上次听到 12:34，要继续吗？」的数据来源（decision 007） */
data class ResumeSuggestion(
    val mediaId: String,
    val positionMs: Long,
    val durationMs: Long,
)

/**
 * 播放器对 UI 暴露的**唯一**状态。
 *
 * UI 不持有 ExoPlayer，也不自己算位置——需要实时位置时轮询 [PlaybackConnection.currentPositionMs]。
 */
data class PlayerUiState(
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    /** 封面地址：本地是 `content://` 或缓存 `file://`，在线是 https 直链；null 时显示占位 */
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val repeatMode: Int = 0,
    val hasQueue: Boolean = false,
    /** 队列快照：每次 `syncState()` 从播放器重建，UI 不缓存 */
    val queue: List<QueueItem> = emptyList(),
    val queueIndex: Int = -1,
    val resumeSuggestion: ResumeSuggestion? = null,
    /** 睡眠定时：播完当前曲停止（PRD FR-P7 的第二种模式） */
    val sleepAfterCurrent: Boolean = false,
    /**
     * 当前曲目**所有候选地址都播不了**时的 mediaId。
     * 一次性事件：UI 消费后要调 `clearPlaybackError()`，否则会重复弹提示。
     */
    val failedMediaId: String? = null,
)
