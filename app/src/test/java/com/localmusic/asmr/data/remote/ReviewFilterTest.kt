package com.localmusic.asmr.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 收藏页的两档（PRD FR-A4，2026-11-01 由"两 tab"改成"设置项 + 单列表"）。
 *
 * `filter` 取值来自**真机抓包**（S-1 的结论）：
 * 我的评价 = 不带 filter；我的进度 = `filter=marked`。
 * 这两个值一旦写反，用户会以为"两个选项是同一份数据"——所以这里把值本身钉死。
 */
class ReviewFilterTest {

    @Test
    fun defaultIsProgress() {
        assertEquals(ReviewFilter.PROGRESS, ReviewFilter.DEFAULT)
        assertEquals("progress", ReviewFilter.DEFAULT.storageValue)
    }

    @Test
    fun unknownStoredValueFallsBackInsteadOfThrowing() {
        assertEquals(ReviewFilter.DEFAULT, ReviewFilter.ofStorage("garbage"))
        assertEquals(ReviewFilter.DEFAULT, ReviewFilter.ofStorage(null))
        assertEquals(ReviewFilter.PROGRESS, ReviewFilter.ofStorage("progress"))
        assertEquals(ReviewFilter.REVIEWED, ReviewFilter.ofStorage("reviewed"))
    }

    @Test
    fun filterValuesMatchTheCapturedRequests() {
        assertEquals("我的进度 = filter=marked（真机抓包）", "marked", ReviewFilter.PROGRESS.apiFilter)
        assertNull("我的评价 = 不带 filter 参数", ReviewFilter.REVIEWED.apiFilter)
    }

    @Test
    fun bothOptionsAreSelectableAndDistinct() {
        val selectable = ReviewFilter.selectable
        assertEquals("两档都要能选，否则设置页那一行不渲染", 2, selectable.size)
        val filters = selectable.map { it.apiFilter }
        assertEquals("两档必须查不同的东西", filters.size, filters.distinct().size)
    }

    @Test
    fun storageValuesAreStable() {
        // DataStore 里存的是这两个字符串，改了等于把用户已经选过的设置弄丢
        assertEquals(listOf("progress", "reviewed"), ReviewFilter.entries.map { it.storageValue })
        assertNotNull(ReviewFilter.PROGRESS)
        assertTrue(ReviewFilter.entries.contains(ReviewFilter.REVIEWED))
    }
}
