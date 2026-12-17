package com.localmusic.asmr.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 断点续传判定。
 *
 * 这些分支在真机上是"下载从中间开始 / 每次续传都从头下 / 文件大小不对"的直接原因，
 * 但用真机复现要等很久，所以全部压成纯函数。
 */
class RangeDecisionTest {

    @Test
    fun freshDownloadStartsAtZero() {
        val plan = RangeDecision.of(status = 200, contentRange = null, contentLength = 500, offset = 0, expectedSize = 500)
        assertEquals(RangeDecision.Action.FRESH, plan.action)
        assertEquals(0L, plan.offset)
        assertEquals(500L, plan.totalSize)
    }

    @Test
    fun serverIgnoringRangeRestartsFromZero() {
        // 带了 Range 但服务器回 200：只能从头写，覆盖 .part
        val plan = RangeDecision.of(status = 200, contentRange = null, contentLength = 800, offset = 300, expectedSize = 800)
        assertEquals(RangeDecision.Action.FRESH, plan.action)
        assertEquals(0L, plan.offset)
    }

    @Test
    fun matchingContentRangeResumes() {
        val plan = RangeDecision.of(
            status = 206,
            contentRange = "bytes 300-799/800",
            contentLength = 500,
            offset = 300,
            expectedSize = 800,
        )
        assertEquals(RangeDecision.Action.RESUME, plan.action)
        assertEquals(300L, plan.offset)
        assertEquals(800L, plan.totalSize)
    }

    @Test
    fun mismatchedStartRestarts() {
        val plan = RangeDecision.of(
            status = 206,
            contentRange = "bytes 0-499/800",
            contentLength = 500,
            offset = 300,
            expectedSize = 800,
        )
        assertEquals(RangeDecision.Action.RESTART, plan.action)
        assertEquals(0L, plan.offset)
    }

    @Test
    fun rangeNotSatisfiableRestarts() {
        val plan = RangeDecision.of(status = 416, contentRange = null, contentLength = 0, offset = 900, expectedSize = 800)
        assertEquals(RangeDecision.Action.RESTART, plan.action)
        assertEquals(0L, plan.offset)
    }

    /**
     * 接口没给 size、服务器只回 `206 + Content-Length`：
     * `Content-Length` 是**剩余长度**，总长必须靠 `offset + Content-Length` 推。
     * 把它当总长会让"续传永远校验失败"。
     */
    @Test
    fun unknownSizeWithPartialContentUsesOffsetPlusLength() {
        val plan = RangeDecision.of(
            status = 206,
            contentRange = "bytes 100-199/*",
            contentLength = 100,
            offset = 100,
            expectedSize = 0,
        )
        assertEquals(RangeDecision.Action.RESUME, plan.action)
        assertEquals(200L, plan.totalSize)
    }

    @Test
    fun expectedSizeWinsOverContentLengthWhenTotalUnknown() {
        val plan = RangeDecision.of(
            status = 206,
            contentRange = null,
            contentLength = 100,
            offset = 0,
            expectedSize = 800,
        )
        // 没有 Content-Range 说明起点不可信 → 重下
        assertEquals(RangeDecision.Action.RESTART, plan.action)
        assertEquals(800L, plan.totalSize)
    }

    @Test
    fun parsesContentRangeVariants() {
        assertEquals(RangeDecision.ContentRange(0, 99, 800), RangeDecision.parseContentRange("bytes 0-99/800"))
        assertEquals(RangeDecision.ContentRange(100, 199, 0), RangeDecision.parseContentRange("bytes 100-199/*"))
        assertEquals(RangeDecision.ContentRange(5, 5, 6), RangeDecision.parseContentRange("Bytes 5-5/6"))
        assertNull(RangeDecision.parseContentRange(null))
        assertNull(RangeDecision.parseContentRange("garbage"))
        assertNull(RangeDecision.parseContentRange("bytes 9-3/10"))
    }
}
