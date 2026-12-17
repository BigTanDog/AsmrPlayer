package com.localmusic.asmr.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverPickTest {

    @Test
    fun emptyListGivesMinusOne() {
        assertEquals(-1, CoverPick.bestIndex(emptyList()))
    }

    @Test
    fun prefersFileNamedCover() {
        val names = listOf("特典1.png", "cover.jpg", "RJ01053742_%E6%8F%92%E7%94%BB.png")
        assertEquals(1, CoverPick.bestIndex(names))
    }

    @Test
    fun prefersChineseCoverWord() {
        assertEquals(1, CoverPick.bestIndex(listOf("a.png", "封面.png")))
    }

    @Test
    fun rjPrefixedImageBeatsPlainScatterShot() {
        assertEquals(1, CoverPick.bestIndex(listOf("特典.png", "RJ01053742.jpg")))
    }

    @Test
    fun fallsBackToFirstImageWhenNoSignal() {
        assertEquals(0, CoverPick.bestIndex(listOf("a.png", "b.png")))
    }

    @Test
    fun shorterNameWinsTieBreak() {
        assertEquals(0, CoverPick.bestIndex(listOf("s1.png", "a-much-longer-scatter-image.png")))
    }
}
