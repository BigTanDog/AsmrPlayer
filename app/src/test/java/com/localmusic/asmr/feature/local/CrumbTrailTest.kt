package com.localmusic.asmr.feature.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 面包屑只有两个边界：根目录不能再退、点当前级不该重新加载。
 * 这两种情况在真机上都不容易稳定复现，所以用单测钉住。
 */
class CrumbTrailTest {

    private val crumbs = listOf(
        Crumb("root", "ASMR"),
        Crumb("work", "RJ01683949_测试作品"),
        Crumb("wav", "wav"),
    )

    @Test
    fun upFromRootReturnsNull() {
        assertNull(CrumbTrail.up(listOf(Crumb("root", "ASMR"))))
    }

    @Test
    fun upDropsLastLevel() {
        assertEquals(listOf("root", "work"), CrumbTrail.up(crumbs)?.map { it.docId })
    }

    @Test
    fun upFromEmptyReturnsNull() {
        assertNull(CrumbTrail.up(emptyList()))
    }

    @Test
    fun toCurrentLevelReturnsNull() {
        assertNull(CrumbTrail.to(crumbs, crumbs.lastIndex))
    }

    @Test
    fun toOutOfRangeReturnsNull() {
        assertNull(CrumbTrail.to(crumbs, -1))
        assertNull(CrumbTrail.to(crumbs, 99))
    }

    @Test
    fun toKeepsTargetLevel() {
        assertEquals(listOf("root"), CrumbTrail.to(crumbs, 0)?.map { it.docId })
        assertEquals(listOf("root", "work"), CrumbTrail.to(crumbs, 1)?.map { it.docId })
    }
}
