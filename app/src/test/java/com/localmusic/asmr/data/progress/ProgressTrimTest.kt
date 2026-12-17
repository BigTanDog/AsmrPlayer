package com.localmusic.asmr.data.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 淘汰策略的边界（PRD §6.4 的「上限 2000」）。
 *
 * 这些数字不是凑的：`2000` 与 `2001` 是"刚好不淘汰"与"必须淘汰一条"的分界，
 * 写错成 `>=` 会每次写入都白扫一遍全表。
 */
class ProgressTrimTest {

    private fun record(id: String, updatedAt: Long) = ProgressRecord(
        mediaId = id,
        positionMs = 10_000,
        durationMs = 600_000,
        updatedAt = updatedAt,
    )

    @Test
    fun underLimitEvictsNothing() {
        val records = (1..1999).map { record("p:$it", it.toLong()) }
        assertTrue(ProgressTrim.evict(records).isEmpty())
    }

    @Test
    fun exactlyAtLimitEvictsNothing() {
        val records = (1..2000).map { record("p:$it", it.toLong()) }
        assertTrue(ProgressTrim.evict(records).isEmpty())
    }

    @Test
    fun oneOverLimitEvictsTheOldest() {
        // 2001 条：最旧的是 updatedAt = 1
        val records = (1..2001).map { record("p:$it", it.toLong()) }
        assertEquals(listOf("p:1"), ProgressTrim.evict(records))
    }

    @Test
    fun overLimitEvictsAllBeyondMax() {
        val records = (1..2005).map { record("p:$it", it.toLong()) }
        // 返回值是"被淘汰的那 5 条"，按 updatedAt 从新到旧排列（只用于删除，顺序不影响结果）
        assertEquals(listOf("p:5", "p:4", "p:3", "p:2", "p:1"), ProgressTrim.evict(records))
    }

    @Test
    fun sameTimestampIsDeterministic() {
        val records = listOf(
            record("b", 100L),
            record("a", 100L),
            record("c", 100L),
        )
        // 时间相同按 mediaId 升序，结果必须可复现
        assertEquals(listOf("c"), ProgressTrim.evict(records, max = 2))
        assertEquals(listOf("c"), ProgressTrim.evict(records.reversed(), max = 2))
    }

    @Test
    fun keepsMostRecentlyUpdated() {
        val records = listOf(
            record("old", 10L),
            record("newest", 300L),
            record("mid", 200L),
        )
        assertEquals(listOf("old"), ProgressTrim.evict(records, max = 2))
    }

    @Test
    fun zeroMaxEvictsEverything() {
        val records = listOf(record("a", 1L), record("b", 2L))
        assertEquals(2, ProgressTrim.evict(records, max = 0).size)
    }
}
