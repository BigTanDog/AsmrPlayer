package com.localmusic.asmr.playback

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 本地音频的内嵌封面（`decisions/008` 第 1 级）。
 *
 * 为什么要落成文件而不是把 `ByteArray` 塞进状态：
 * 1. `PlayerUiState` 是 data class，`ByteArray` 会让 equals 失效，每帧都触发重组；
 * 2. 通知栏与锁屏要的是 `artworkUri`，media3 的 BitmapLoader 读 `file://` 天然支持；
 * 3. 同一首反复解码 `MediaMetadataRetriever` 很贵（几十毫秒），缓存到磁盘只解一次。
 */
class ArtworkStore(private val context: Context) {

    private val dir: File by lazy {
        File(context.cacheDir, "covers").apply { mkdirs() }
    }

    /** @return `file://` 地址；该文件没有内嵌图时返回 null */
    suspend fun embeddedCoverUri(mediaUri: Uri, cacheKey: String): String? =
        withContext(Dispatchers.IO) {
            val target = File(dir, "${cacheKey.hashCode().toUInt()}.img")
            if (target.exists() && target.length() > 0) return@withContext Uri.fromFile(target).toString()

            val bytes = runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, mediaUri)
                    retriever.embeddedPicture
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()

            if (bytes == null || bytes.isEmpty()) return@withContext null

            runCatching {
                target.writeBytes(bytes)
                Uri.fromFile(target).toString()
            }.getOrNull()
        }
}
