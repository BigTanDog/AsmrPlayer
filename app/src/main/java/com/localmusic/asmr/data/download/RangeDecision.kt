package com.localmusic.asmr.data.download

/**
 * 断点续传的判定（TDD §9.3 / S7 计划 §5.3）。
 *
 * 抽成纯函数是因为这一块**最容易被"看起来能跑"骗过去**：
 * 单测里一路 200 全绿，真机上碰到 `206` 起点不对、`416` 范围越界、服务器不认 Range，
 * 表现是"下载从中间开始、文件校验失败"或"每次续传都从头下"。
 */
object RangeDecision {

    enum class Action {
        /** 从 0 开始写（新文件，或服务器不认 Range，或 416 重启） */
        FRESH,

        /** 从 offset 续写 */
        RESUME,

        /** 起点对不上：删掉 .part 重下 */
        RESTART,
    }

    /**
     * @param status HTTP 状态码
     * @param contentRange `Content-Range: bytes 100-199/200` 的原文；没有就 null
     * @param contentLength `Content-Length`；206 时它是**剩余长度**不是总长
     * @param offset 请求时 `.part` 已有的字节数
     * @param expectedSize 接口给的 size；0 表示不知道
     */
    data class Plan(
        val action: Action,
        /** 写盘起点 */
        val offset: Long,
        /** 这个文件的**总长**；0 表示三方都不知道 */
        val totalSize: Long,
    )

    fun of(
        status: Int,
        contentRange: String?,
        contentLength: Long,
        offset: Long,
        expectedSize: Long,
    ): Plan {
        val range = parseContentRange(contentRange)

        return when {
            // 416：.part 比远端文件还长（远端变小了），只能归零重下
            status == 416 -> Plan(Action.RESTART, 0L, expectedSize)

            status == 206 -> when {
                // 起点对不上 = 服务器给的区间不是我们要的那段，续写会写串
                range == null -> Plan(Action.RESTART, 0L, totalOf(range, contentLength, offset, expectedSize))
                range.start != offset -> Plan(Action.RESTART, 0L, totalOf(range, contentLength, offset, expectedSize))
                else -> Plan(Action.RESUME, offset, totalOf(range, contentLength, offset, expectedSize))
            }

            // 200：服务器不认 Range（或本来就没带 Range），从头写
            status in 200..299 -> Plan(Action.FRESH, 0L, sizeOf(contentLength, expectedSize))

            else -> Plan(Action.RESTART, 0L, expectedSize)
        }
    }

    /** 总长判定优先级：`Content-Range` 的 total > 接口 size > `offset + Content-Length` */
    private fun totalOf(range: ContentRange?, contentLength: Long, offset: Long, expectedSize: Long): Long =
        range?.total?.takeIf { it > 0L }
            ?: expectedSize.takeIf { it > 0L }
            ?: (offset + contentLength).takeIf { it > 0L }
            ?: 0L

    private fun sizeOf(contentLength: Long, expectedSize: Long): Long =
        expectedSize.takeIf { it > 0L } ?: contentLength.takeIf { it > 0L } ?: 0L

    data class ContentRange(val start: Long, val end: Long, val total: Long)

    /**
     * 解析 `bytes 100-199/200`。
     *
     * `/` 后面也可能是 `*`（总长未知），此时 total 返回 0；
     * 格式不对一律返回 null，交给调用方按"起点不可信"处理。
     */
    fun parseContentRange(value: String?): ContentRange? {
        val text = value?.trim() ?: return null
        if (!text.startsWith("bytes", ignoreCase = true)) return null
        val spec = text.substringAfter(' ', "").trim()
        val rangePart = spec.substringBefore('/').trim()
        val totalPart = spec.substringAfter('/', "").trim()
        val start = rangePart.substringBefore('-').trim().toLongOrNull() ?: return null
        val end = rangePart.substringAfter('-', "").trim().toLongOrNull() ?: return null
        if (start < 0 || end < start) return null
        val total = if (totalPart == "*") 0L else totalPart.toLongOrNull() ?: 0L
        return ContentRange(start, end, total)
    }
}
