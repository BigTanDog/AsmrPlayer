package com.localmusic.asmr.data.remote

import com.localmusic.asmr.core.FileNames
import com.localmusic.asmr.data.remote.dto.TrackNodeDto

enum class TrackKind { AUDIO, SUBTITLE, IMAGE, VIDEO, OTHER }

/**
 * 拍平后的音轨。
 *
 * [folderPath] 是**必须**的：字幕匹配只在同一目录内进行（TDD §10.1）。
 * 少了它，`mp3/01.mp3` 和 `wav/01.mp3` 会互相抢字幕。
 */
data class FlatTrack(
    val title: String,
    val hash: String?,
    val kind: TrackKind,
    val folderPath: String,
    val durationMs: Long,
    val size: Long,
    val streamUrl: String?,
    val lowQualityUrl: String?,
    /**
     * 下载直链（`mediaDownloadUrl`）。**与 [streamUrl] 不是一回事**：
     * 前者是"存下来"的地址（CDN，`Content-Disposition: attachment`），
     * 后者是"边下边播"的地址。S7 起才有字段，默认 null 不破坏既有构造点。
     */
    val downloadUrl: String? = null,
)

object TrackTree {

    /** 防异常结构：真有作品嵌到第八层以下，多出来的直接忽略并保留已收集的 */
    const val MAX_DEPTH = 8

    private val AUDIO_EXT = setOf("mp3", "wav", "flac", "m4a", "aac", "ogg", "opus", "wma")
    private val SUBTITLE_EXT = setOf("vtt", "lrc", "srt", "ass")
    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
    private val VIDEO_EXT = setOf("mp4", "mkv", "avi", "mov", "webm")

    fun flatten(nodes: List<TrackNodeDto>?, maxDepth: Int = MAX_DEPTH): List<FlatTrack> {
        val out = ArrayList<FlatTrack>()
        walk(nodes.orEmpty(), "", 0, maxDepth, out)
        return out
    }

    private fun walk(
        nodes: List<TrackNodeDto>,
        parentPath: String,
        depth: Int,
        maxDepth: Int,
        out: MutableList<FlatTrack>,
    ) {
        if (depth > maxDepth) return
        nodes.forEach { node ->
            val title = node.title.orEmpty()
            val children = node.children.orEmpty()
            if (children.isNotEmpty() || node.type.equals("folder", true)) {
                val path = if (parentPath.isEmpty()) title else "$parentPath/$title"
                walk(children, path, depth + 1, maxDepth, out)
                return@forEach
            }

            val kind = kindOf(node.type, title)
            // 视频（预览片）不参与播放与歌词，但仍要能统计出来，所以保留为 VIDEO
            out += FlatTrack(
                title = title,
                hash = node.hash,
                kind = kind,
                folderPath = parentPath,
                durationMs = (node.duration * 1000.0).toLong(),
                size = node.size,
                streamUrl = node.mediaStreamUrl?.takeIf { it.isNotBlank() },
                lowQualityUrl = node.streamLowQualityUrl?.takeIf { it.isNotBlank() },
                downloadUrl = node.mediaDownloadUrl?.takeIf { it.isNotBlank() },
            )
        }
    }

    /**
     * `type` 优先、扩展名兜底。
     *
     * **`text` 不等于字幕**：实测（S4 spike 1）某作品的 16 个 `text` 节点**全是 `.txt` 台本**，
     * 一个 `.vtt` 都没有。把 `text` 直接判成字幕，会让「字幕 n」显示 16 而点进去一句词都没有。
     * 所以 `text` 必须再看扩展名，只有 `.vtt/.lrc/.srt/.ass` 才算字幕，`.txt` 归 OTHER。
     *
     * `type` 的实测取值只有 5 种：`folder / audio / text / image / other`（`other` 是 pdf）。
     */
    fun kindOf(type: String?, title: String): TrackKind {
        when (type?.lowercase()) {
            "audio", "voice", "sound" -> return TrackKind.AUDIO
            "image", "picture", "photo", "cover" -> return TrackKind.IMAGE
            "video", "movie" -> return TrackKind.VIDEO
            // text / other / 未知 一律交给扩展名判断
        }
        return kindOfExtension(title)
    }

    /**
     * 这条音轨还有没有任何取流方式。
     *
     * 三级候选链的第三级是"按 hash 拼 api/media/stream"，所以**有 hash 就还有救**；
     * 只有三者全空（接口给了个空节点）才是真的播不了，界面要置灰（TDD §14）。
     */
    fun canResolve(track: FlatTrack): Boolean =
        track.hash != null || track.streamUrl != null || track.lowQualityUrl != null

    fun kindOfExtension(title: String): TrackKind {
        val ext = title.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in AUDIO_EXT -> TrackKind.AUDIO
            in SUBTITLE_EXT -> TrackKind.SUBTITLE
            in IMAGE_EXT -> TrackKind.IMAGE
            in VIDEO_EXT -> TrackKind.VIDEO
            else -> TrackKind.OTHER
        }
    }

    /**
     * 播放队列只取音频，顺序按「目录 + 标题自然序」。
     *
     * 自然序必须复用 [FileNames.NaturalOrder]——S1 已经把它定为全工程唯一排序入口，
     * 这里再写一份就会出现在线 `10.mp3` 排在 `2.mp3` 前面的经典 bug。
     */
    fun playableQueue(all: List<FlatTrack>, folder: String? = null): List<FlatTrack> =
        all.asSequence()
            .filter { it.kind == TrackKind.AUDIO && it.hash != null }
            .filter { folder == null || it.folderPath == folder }
            .sortedWith(
                compareBy<FlatTrack> { it.folderPath }
                    .thenBy(FileNames.NaturalOrder) { it.title }
            )
            .toList()
}
