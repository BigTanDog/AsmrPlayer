package com.localmusic.asmr.core.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricParserTest {

    @Test
    fun parsesBasicVtt() {
        val vtt = """
            WEBVTT

            00:00:01.000 --> 00:00:03.500
            こんにちは

            00:00:04.000 --> 00:00:06.000
            おやすみ
        """.trimIndent()

        val lines = LyricParser.parse("a.vtt", vtt)
        assertEquals(2, lines.size)
        assertEquals(1_000L, lines[0].startMs)
        assertEquals(3_500L, lines[0].endMs)
        assertEquals("こんにちは", lines[0].text)
    }

    @Test
    fun skipsNoteAndStyleBlocks() {
        val vtt = """
            WEBVTT
            NOTE 这是注释
            不该出现

            STYLE
            ::cue { color: red }

            00:00:02,000 --> 00:00:04,000
            正文
        """.trimIndent()

        val lines = LyricParser.parse("a.vtt", vtt)
        assertEquals(1, lines.size)
        assertEquals("正文", lines[0].text)
    }

    @Test
    fun stripsInlineTags() {
        val vtt = """
            WEBVTT

            00:00:01.000 --> 00:00:02.000
            <c.yellow>色</c>だけ<v 声>残る</v>
        """.trimIndent()

        assertEquals("色だけ残る", LyricParser.parse("a.vtt", vtt).first().text)
    }

    @Test
    fun fillsMissingEndFromNextStart() {
        val vtt = """
            WEBVTT

            00:00:01.000 --> 00:00:01.000
            一

            00:00:05.000 --> 00:00:06.000
            二
        """.trimIndent()

        val lines = LyricParser.parse("a.vtt", vtt)
        assertTrue("结束时间缺失时要拿下一句的 start 补", lines[0].endMs >= 5_000)
    }

    @Test
    fun parsesLrcWithMultipleTags() {
        val lrc = """
            [ar:某社团]
            [00:10.00][01:20.50]同一句
            [00:15.20]第二句
        """.trimIndent()

        val lines = LyricParser.parse("a.lrc", lrc)
        assertEquals(3, lines.size)
        // 按时间排序后：10.00 -> 15.20 -> 80.50
        assertEquals(10_000L, lines[0].startMs)
        assertEquals(15_200L, lines[1].startMs)
        assertEquals(80_500L, lines[2].startMs)
        assertEquals("同一句", lines[2].text)
    }

    @Test
    fun appliesLrcOffset() {
        val lrc = """
            [offset:500]
            [00:10.00]晚半秒
        """.trimIndent()

        assertEquals(10_500L, LyricParser.parse("a.lrc", lrc).first().startMs)
    }

    @Test
    fun brokenContentYieldsEmptyInsteadOfCrash() {
        assertTrue(LyricParser.parse("a.vtt", "完全不不是字幕").isEmpty())
        assertTrue(LyricParser.parse("a.lrc", "\u0000\u0001binary").isEmpty())
    }

    @Test
    fun indexAtFindsCurrentLine() {
        val lines = listOf(
            LyricLine(0, 1_000, "a"),
            LyricLine(1_000, 2_000, "b"),
            LyricLine(2_000, 3_000, "c"),
        )
        assertEquals(0, LyricParser.indexAt(lines, 500))
        assertEquals(1, LyricParser.indexAt(lines, 1_500))
        assertEquals(2, LyricParser.indexAt(lines, 2_999))
    }

    @Test
    fun indexAtBeforeFirstLineIsMinusOne() {
        val lines = listOf(LyricLine(5_000, 6_000, "a"))
        assertEquals(-1, LyricParser.indexAt(lines, 100))
    }

    @Test
    fun parseVttTimeAcceptsBothSeparators() {
        assertEquals(62_500L, LyricParser.parseVttTime("00:01:02.500"))
        assertEquals(62_500L, LyricParser.parseVttTime("00:01:02,500"))
        assertEquals(62_500L, LyricParser.parseVttTime("01:02.500"))
        assertEquals(-1L, LyricParser.parseVttTime("garbage"))
    }
}
