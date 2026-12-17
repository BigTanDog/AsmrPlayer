package com.localmusic.asmr.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SizeFormatTest {

    @Test
    fun zeroBytes() {
        assertEquals("0 B", fmtSize(0L))
    }

    @Test
    fun negativeIsClamped() {
        assertEquals("0 B", fmtSize(-1L))
    }

    @Test
    fun belowOneKiloStaysBytes() {
        assertEquals("512 B", fmtSize(512L))
        assertEquals("1023 B", fmtSize(1023L))
    }

    @Test
    fun exactKiloDropsDecimal() {
        assertEquals("1 KB", fmtSize(1024L))
        assertEquals("1 MB", fmtSize(1024L * 1024L))
    }

    @Test
    fun keepsOneDecimalWhenNeeded() {
        // 860 * 1024 * 1024 —— PRD §6.6 的示例写法就是 `860 MB`
        assertEquals("860 MB", fmtSize(860L * 1024L * 1024L))
        assertEquals("4.1 GB", fmtSize(4_402_341_478L))
    }

    @Test
    fun terabyteRange() {
        assertEquals("1 TB", fmtSize(1024L * 1024L * 1024L * 1024L))
    }
}
