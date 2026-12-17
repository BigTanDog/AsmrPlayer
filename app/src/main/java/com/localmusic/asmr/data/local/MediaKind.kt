package com.localmusic.asmr.data.local

/**
 * 条目类型。**只按扩展名判定**，MIME 仅用来识别目录（TDD §7.5）。
 *
 * 原因：部分 ROM 对 wav / flac 报的 MIME 是 `application/octet-stream`，
 * 信 MIME 会把这些文件判成「未知」直接不显示。
 */
enum class MediaKind {
    FOLDER,
    AUDIO,
    SUBTITLE,
    IMAGE,
    ARCHIVE,
    OTHER,
}

private val AUDIO_EXT = setOf("mp3", "wav", "flac", "m4a", "ogg", "aac", "opus", "wma")
private val SUBTITLE_EXT = setOf("vtt", "lrc")
private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "bmp")
private val ARCHIVE_EXT = setOf("zip")

fun mediaKindOf(displayName: String, isDirectory: Boolean): MediaKind {
    if (isDirectory) return MediaKind.FOLDER
    val ext = displayName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        in AUDIO_EXT -> MediaKind.AUDIO
        in SUBTITLE_EXT -> MediaKind.SUBTITLE
        in IMAGE_EXT -> MediaKind.IMAGE
        in ARCHIVE_EXT -> MediaKind.ARCHIVE
        else -> MediaKind.OTHER
    }
}

/** 作品文件夹命名约定：`RJ01683949_标题` */
private val WORK_DIR = Regex("^RJ\\d+_.*$", RegexOption.IGNORE_CASE)

/**
 * 作品目录判定。
 *
 * 本地列表按约定只认大写 `RJ`（[ignoreCase] = false）；下载状态扫描对接口/旧文件更宽容，
 * 传 `ignoreCase = true`，否则小写 `rj123_标题` 会被判成"不是作品"。
 */
fun isWorkDirectory(displayName: String, ignoreCase: Boolean = false): Boolean =
    WORK_DIR.matches(displayName) && (ignoreCase || displayName.startsWith("RJ"))
