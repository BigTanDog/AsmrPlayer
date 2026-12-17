package com.localmusic.asmr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TDD §7.6 的正反例：asmr 作品几乎全用 `01_ 02_` 编号，
 * 字符串排序会排成 `01 10 2`，这里锁死自然序。
 */
class FileNamesTest {

    @Test
    fun numericOrderIsNotLexicographic() {
        assertTrue(FileNames.compare("02_導入.mp3", "10_本編.mp3") < 0)
        assertTrue(FileNames.compare("10_本編.mp3", "02_導入.mp3") > 0)
    }

    @Test
    fun singleDigitBeforeDoubleDigit() {
        assertTrue(FileNames.compare("2.wav", "10.wav") < 0)
    }

    @Test
    fun leadingZerosDoNotBreakEquality() {
        assertEquals(0, FileNames.compare("01.mp3", "1.mp3"))
        assertEquals(0, FileNames.compare("001.mp3", "01.mp3"))
    }

    @Test
    fun textPartIsCaseInsensitive() {
        assertEquals(0, FileNames.compare("Track.MP3", "track.mp3"))
    }

    @Test
    fun longerNumberWinsWhenPrefixMatches() {
        assertTrue(FileNames.compare("Tr1.mp3", "Tr10.mp3") < 0)
        assertTrue(FileNames.compare("Tr2.mp3", "Tr10.mp3") < 0)
    }

    @Test
    fun sortingAListProducesExpectedSequence() {
        val input = listOf("10_本編.mp3", "2_導入.mp3", "1_説明.mp3")
        val sorted = input.sortedWith(FileNames.NaturalOrder)
        assertEquals(listOf("1_説明.mp3", "2_導入.mp3", "10_本編.mp3"), sorted)
    }

    @Test
    fun mixedJapaneseAndDigitsStillSortNaturally() {
        val input = listOf("その他", "01_導入", "02_本編", "特典")
        val sorted = input.sortedWith(FileNames.NaturalOrder)
        // 数字在前（'0' < 'そ'/'特'），数字之间按数值
        assertEquals(listOf("01_導入", "02_本編", "その他", "特典"), sorted)
    }
}
