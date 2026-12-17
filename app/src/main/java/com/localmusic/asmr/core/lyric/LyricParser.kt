package com.localmusic.asmr.core.lyric

data class LyricLine(val startMs: Long, val endMs: Long, val text: String)

/**
 * VTT / LRC 解析（TDD §10.2 / §10.3）。
 *
 * 原则：**解析失败只能降级成"没有歌词"，不允许抛异常**——
 * 它会跑在播放页里，为了一条坏字幕把播放器搞崩不值得。
 */
object LyricParser {

    private val VTT_TIMING = Regex(
        """(\d{1,2}:)?\d{1,2}:\d{2}[.,]\d{1,3}\s*-->\s*(\d{1,2}:)?\d{1,2}:\d{2}[.,]\d{1,3}"""
    )
    private val LRC_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val LRC_META = Regex("""^\[(ar|ti|al|by|offset|re|ve):.*]$""", RegexOption.IGNORE_CASE)
    private val INLINE_TAG = Regex("""<[^>]*>""")

    fun parse(fileName: String, content: String): List<LyricLine> {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return runCatching {
            when (ext) {
                "lrc" -> parseLrc(content)
                "vtt" -> parseVtt(content)
                else -> parseVtt(content).ifEmpty { parseLrc(content) }
            }
        }.getOrDefault(emptyList()).fixMissingEnd()
    }

    /** 部分 VTT 的 cue 没有结束时间（或与下一条重叠），用下一条的 start 补齐 */
    private fun List<LyricLine>.fixMissingEnd(): List<LyricLine> = mapIndexed { index, line ->
        if (line.endMs > line.startMs) {
            line
        } else {
            val next = getOrNull(index + 1)?.startMs ?: (line.startMs + 3_000)
            line.copy(endMs = maxOf(next, line.startMs + 500))
        }
    }

    fun parseVtt(content: String): List<LyricLine> {
        val lines = content.replace("\r\n", "\n").split('\n')
        val out = ArrayList<LyricLine>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i].trim()
            if (raw.isEmpty() || raw.startsWith("WEBVTT") || raw.startsWith("NOTE") ||
                raw.startsWith("STYLE") || raw.startsWith("REGION")
            ) {
                i++
                continue
            }
            if (!VTT_TIMING.containsMatchIn(raw)) {
                i++      // cue 标识行或普通文本，跳过
                continue
            }

            val times = raw.split("-->")
            val start = parseVttTime(times.getOrNull(0).orEmpty())
            val end = parseVttTime(times.getOrNull(1).orEmpty().trim().substringBefore(' '))
            i++

            val text = StringBuilder()
            while (i < lines.size && lines[i].trim().isNotEmpty()) {
                if (text.isNotEmpty()) text.append('\n')
                text.append(INLINE_TAG.replace(lines[i].trim(), ""))
                i++
            }
            if (start >= 0 && text.isNotBlank()) {
                out += LyricLine(start, if (end > start) end else -1L, text.toString())
            }
        }
        return out.sortedBy { it.startMs }
    }

    fun parseLrc(content: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        var offsetMs = 0L

        content.replace("\r\n", "\n").split('\n').forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            if (LRC_META.matches(line)) {
                if (line.startsWith("[offset:", true)) {
                    offsetMs = line.substringAfter(':').substringBefore(']').trim()
                        .toLongOrNull() ?: 0L
                }
                return@forEach
            }

            val tags = LRC_TAG.findAll(line).toList()
            if (tags.isEmpty()) return@forEach
            val text = INLINE_TAG.replace(LRC_TAG.replace(line, ""), "").trim()
            if (text.isEmpty()) return@forEach

            tags.forEach { tag ->
                val minutes = tag.groupValues[1].toLongOrNull() ?: return@forEach
                val seconds = tag.groupValues[2].toLongOrNull() ?: return@forEach
                val fraction = tag.groupValues[3]
                val millis = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.take(3).toLong()
                }
                out += LyricLine(minutes * 60_000 + seconds * 1_000 + millis + offsetMs, -1L, text)
            }
        }
        return out.sortedBy { it.startMs }
    }

    /** `00:01:02.500` / `01:02.500` / `01:02,500` 都接受；失败返回 -1 */
    fun parseVttTime(raw: String): Long {
        val cleaned = raw.trim().substringBefore(' ')
        val body = cleaned.replace(',', '.')
        val parts = body.split(':')
        return runCatching {
            when (parts.size) {
                3 -> {
                    val h = parts[0].toLong()
                    val m = parts[1].toLong()
                    val s = parts[2].toDouble()
                    h * 3_600_000 + m * 60_000 + (s * 1000).toLong()
                }
                2 -> {
                    val m = parts[0].toLong()
                    val s = parts[1].toDouble()
                    m * 60_000 + (s * 1000).toLong()
                }
                else -> -1L
            }
        }.getOrDefault(-1L)
    }

    /** 二分查找当前行；没有命中返回 -1（不是 0——0 会让第一行永远高亮） */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.size - 1
        var result = -1
        while (low <= high) {
            val mid = (low + high) / 2
            val line = lines[mid]
            if (positionMs < line.startMs) {
                high = mid - 1
            } else {
                result = mid
                low = mid + 1
            }
        }
        if (result < 0) return -1
        val line = lines[result]
        // 有明确结束时间时，超出就算"空档"
        return if (line.endMs > line.startMs && positionMs > line.endMs) -1 else result
    }
}
