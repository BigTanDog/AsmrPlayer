package com.localmusic.asmr.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSearchTest {

    private fun entry(name: String, docId: String = name) = LocalEntry(
        docId = docId,
        name = name,
        kind = MediaKind.AUDIO,
    )

    @Test
    fun blankQueryMatchesEverything() {
        assertTrue(LocalSearch.matches("01 導入.mp3", ""))
        assertTrue(LocalSearch.matches("01 導入.mp3", "   "))
        val all = listOf(entry("a"), entry("b"))
        assertEquals(all, LocalSearch.filter(all, "  "))
    }

    @Test
    fun substringMatchIsCaseInsensitive() {
        // 这一条是回归用例：写成前缀匹配时 "03" 找不到 "Track03"
        assertTrue(LocalSearch.matches("Track03 本編.mp3", "track03"))
        assertTrue(LocalSearch.matches("Track03 本編.mp3", "03"))
        assertFalse(LocalSearch.matches("Track03 本編.mp3", "track04"))
    }

    @Test
    fun matchesChineseAndJapaneseNames() {
        assertTrue(LocalSearch.matches("【简体中文版】复仇式绿奴play.mp3", "简体"))
        assertTrue(LocalSearch.matches("01_導入.mp3", "導入"))
        assertFalse(LocalSearch.matches("01_導入.mp3", "特典"))
    }

    @Test
    fun filterKeepsOnlyHits() {
        val entries = listOf(
            entry("01_導入.mp3"),
            entry("02_本編.mp3"),
            entry("03_おまけ.mp3"),
        )
        val hits = LocalSearch.filter(entries, "本編")
        assertEquals(1, hits.size)
        assertEquals("02_本編.mp3", hits.first().name)
    }

    @Test
    fun noHitReturnsEmptyList() {
        assertTrue(LocalSearch.filter(listOf(entry("a.mp3")), "zzz").isEmpty())
    }
}
