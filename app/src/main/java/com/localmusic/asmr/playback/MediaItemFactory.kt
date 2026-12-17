package com.localmusic.asmr.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

object MediaItemFactory {

    const val EXTRA_PROGRESS_KEY = "progressKey"
    const val EXTRA_REL_PATH = "relPath"

    /**
     * 在线条目所属作品的 id。
     *
     * 重启后队列是从快照装回来的，`FlatTrack` 全丢了；靠这个字段才能再拉一次
     * `/api/tracks/{id}` 把字幕配回来（R11）。本地条目不带它。
     */
    const val EXTRA_WORK_ID = "workId"

    /**
     * 本地条目。
     *
     * - `mediaId` 用 documentId：**只用于播放器内部定位**，不参与进度主键；
     * - [progressKey] 用 `local:{rootKey}:{相对路径}`：换机/重新授权后依然稳定（TDD §5.4）。
     */
    fun local(
        docId: String,
        uri: Uri,
        title: String,
        artist: String?,
        progressKey: String,
        relativePath: String,
        artworkUri: String? = null,
    ): MediaItem {
        val extras = Bundle().apply {
            putString(EXTRA_PROGRESS_KEY, progressKey)
            putString(EXTRA_REL_PATH, relativePath)
        }
        return MediaItem.Builder()
            .setMediaId(PlaybackIds.local(docId))
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setArtworkUri(artworkUri?.let(Uri::parse))
                    .setExtras(extras)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    /**
     * 在线音轨。
     *
     * `mediaId` 与进度主键**用同一个字符串** `asmr:{hash}`（`decisions/009`）——
     * 这样切 mp3/wav/flac 分支时 hash 不变，进度自动共享，不需要额外做映射。
     */
    fun remote(
        hash: String,
        title: String,
        artist: String?,
        streamUrl: String,
        coverUrl: String?,
        /** 所属作品 id：快照落盘后要靠它重新配字幕（R11），拿不到就传 null */
        workId: Long? = null,
    ): MediaItem {
        // 前缀与拼法只认 PlaybackIds：详情页高亮也按同一份契约比对（R9）
        val mediaId = PlaybackIds.remote(hash)
        val extras = Bundle().apply {
            putString(EXTRA_PROGRESS_KEY, mediaId)
            putString(EXTRA_REL_PATH, hash)
            workId?.takeIf { it > 0L }?.let { putLong(EXTRA_WORK_ID, it) }
        }
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setUri(streamUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setArtworkUri(coverUrl?.let(Uri::parse))
                    .setExtras(extras)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    /**
     * 从落盘的快照重建 MediaItem（R4 反馈 #5）。
     *
     * 字段一一对回去：[SnapshotItem.uri] 是当时的播放地址，[SnapshotItem.candidates]
     * 由调用方重新塞进候选链，所以恢复出来的在线曲目照样能降级换线。
     * local / remote 两个工厂方法的 extras 约定（progressKey / relPath）在这里保持原样，
     * 否则恢复出来的曲目不记进度、通知栏也认不出它。
     */
    fun restore(item: SnapshotItem): MediaItem {
        val extras = Bundle().apply {
            item.progressKey?.let { putString(EXTRA_PROGRESS_KEY, it) }
            item.relPath?.let { putString(EXTRA_REL_PATH, it) }
            // 老快照没有这一项（R11 之前落盘的），值为 0 就不写：
            // 播放器那边会退回"从 asmr:{workId}/{fileId} 反解"，两条路都堵死才算没救
            if (item.workId > 0L) putLong(EXTRA_WORK_ID, item.workId)
        }
        return MediaItem.Builder()
            .setMediaId(item.mediaId)
            .setUri(item.uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.artist)
                    .setArtworkUri(item.artworkUri?.takeIf { it.isNotBlank() }?.let(Uri::parse))
                    // 时长只能从快照来：恢复后不 prepare，播放器自己不知道长度
                    .apply { if (item.durationMs > 0L) setDurationMs(item.durationMs) }
                    .setExtras(extras)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    /** 取进度主键；拿不到说明这条 MediaItem 不是本地音频，返回 null 即"不记进度" */
    fun progressKeyOf(item: MediaItem): String? =
        item.mediaMetadata.extras?.getString(EXTRA_PROGRESS_KEY)
}
