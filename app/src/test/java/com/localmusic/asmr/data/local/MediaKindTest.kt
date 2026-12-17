package com.localmusic.asmr.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 类型只按扩展名判定（TDD §7.5）：
 * 部分 ROM 对 wav / flac 报 `application/octet-stream`，信 MIME 会把它们判成未知。
 */
class MediaKindTest {

    @Test
    fun audioExtensionsAreRecognised() {
        assertEquals(MediaKind.AUDIO, mediaKindOf("01_導入.mp3", isDirectory = false))
        assertEquals(MediaKind.AUDIO, mediaKindOf("01_導入.WAV", isDirectory = false))
        assertEquals(MediaKind.AUDIO, mediaKindOf("a.flac", isDirectory = false))
        assertEquals(MediaKind.AUDIO, mediaKindOf("a.m4a", isDirectory = false))
        assertEquals(MediaKind.AUDIO, mediaKindOf("a.opus", isDirectory = false))
    }

    @Test
    fun subtitleAndImageAndArchive() {
        assertEquals(MediaKind.SUBTITLE, mediaKindOf("01_導入.mp3.vtt", isDirectory = false))
        assertEquals(MediaKind.SUBTITLE, mediaKindOf("01_導入.lrc", isDirectory = false))
        assertEquals(MediaKind.IMAGE, mediaKindOf("cover.JPG", isDirectory = false))
        assertEquals(MediaKind.IMAGE, mediaKindOf("01.webp", isDirectory = false))
        assertEquals(MediaKind.ARCHIVE, mediaKindOf("RJ01683949_标题.zip", isDirectory = false))
    }

    @Test
    fun unknownAndExtensionlessAreOther() {
        assertEquals(MediaKind.OTHER, mediaKindOf("台本.txt", isDirectory = false))
        assertEquals(MediaKind.OTHER, mediaKindOf("README", isDirectory = false))
    }

    @Test
    fun directoryWinsOverExtension() {
        // 文件夹名叫 xxx.mp3 也必须判成 FOLDER，否则会被当成音频点开
        assertEquals(MediaKind.FOLDER, mediaKindOf("01_導入.mp3", isDirectory = true))
    }

    @Test
    fun workDirectoryNamePattern() {
        assertTrue(isWorkDirectory("RJ01683949_满载气息音"))
        assertTrue(isWorkDirectory("RJ123_x"))
        // 小写 rj 不是约定格式
        assertFalse(isWorkDirectory("rj123_x"))
        // 没有下划线分不出标题
        assertFalse(isWorkDirectory("RJ123"))
        // 普通文件夹
        assertFalse(isWorkDirectory("特典"))
    }
}
