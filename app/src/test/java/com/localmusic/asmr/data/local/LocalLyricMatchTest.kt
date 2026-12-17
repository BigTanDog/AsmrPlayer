package com.localmusic.asmr.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 本地字幕匹配。实测样本是
 * `01：プロローグ.mp3` + `01：プロローグ.mp3.lrc`（全角冒号 + 日文 + 同目录），
 * 所以这里要专门覆盖"看起来会出现编码/命名麻烦"的文件名。
 */
class LocalLyricMatchTest {

    @Test
    fun matchesFullNameLrc() {
        val name = "01：プロローグ.mp3"
        assertEquals(
            "$name.lrc",
            LocalLyricMatch.pick(name, listOf(name, "$name.lrc")),
        )
    }

    @Test
    fun matchesStemLrc() {
        assertEquals(
            "01.mp3.lrc",
            LocalLyricMatch.pick("01.mp3", listOf("01.lrc", "01.mp3.lrc")),
        )
    }

    @Test
    fun vttWinsOverLrc() {
        val subs = listOf("01.mp3.lrc", "01.mp3.vtt")
        assertEquals("01.mp3.vtt", LocalLyricMatch.pick("01.mp3", subs))
    }

    @Test
    fun ignoresUnrelatedSubtitles() {
        assertNull(LocalLyricMatch.pick("01.mp3", listOf("02.mp3.lrc", "03.mp3.vtt")))
    }

    @Test
    fun caseInsensitiveExtension() {
        assertEquals("01.MP3.LRC", LocalLyricMatch.pick("01.mp3", listOf("01.MP3.LRC")))
    }

    @Test
    fun emptySubtitleListGivesNull() {
        assertNull(LocalLyricMatch.pick("01.mp3", emptyList()))
    }
}
