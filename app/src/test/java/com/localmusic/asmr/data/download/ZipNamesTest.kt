package com.localmusic.asmr.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * zip 内文件名的清洗。
 *
 * 每条用例都对应一个**真实会踩的坑**，不是为覆盖率凑数：
 * 字节超限（ext4 单段 255）、扩展名被截掉（`.mp3.vtt`）、撞名、Windows 保留名。
 */
class ZipNamesTest {

    private fun utf8Length(text: String) = text.toByteArray(Charsets.UTF_8).size

    @Test
    fun normalJapaneseNameIsUntouched() {
        assertEquals("01_導入.mp3", ZipNames.sanitizeFile("01_導入.mp3"))
        assertEquals("【日文版】满载气息音×深入舔耳.jpg", ZipNames.sanitizeFile("【日文版】满载气息音×深入舔耳.jpg"))
    }

    @Test
    fun illegalCharsBecomeFullWidth() {
        assertEquals("a／b：c？d＊e＂f＜g＞h｜i＼j.mp3", ZipNames.sanitizeFile("a/b:c?d*e\"f<g>h|i\\j.mp3"))
    }

    @Test
    fun controlCharsBecomeUnderscore() {
        assertEquals("a_b.mp3", ZipNames.sanitizeFile("a\u0001b.mp3"))
    }

    /**
     * 关键回归：130 个日文字符 + `.mp3.vtt`。
     *
     * v1.0 的"全路径 120 字符截断"会同时犯两个错：不砍字节（130 字 ≈ 390 字节 > 255）
     * 且可能把 `.vtt` 截掉。这里同时钉死"超了要砍"和"砍完扩展名还在"。
     */
    @Test
    fun longJapaneseNameTruncatedByBytesAndKeepsExtension() {
        val longName = "あ".repeat(130) + ".mp3.vtt"
        val result = ZipNames.sanitizeFile(longName)

        assertTrue("必须按字节限长", utf8Length(result) <= ZipNames.MAX_SEGMENT_BYTES)
        assertTrue("扩展名不能被截掉", result.endsWith(".mp3.vtt"))
        assertTrue("名称前半段要保留", result.startsWith("あああ"))
    }

    @Test
    fun truncationNeverSplitsMultiByteChar() {
        // 上限卡在字符中间时，不能出现半个 UTF-8 序列（表现为乱码方块）
        val text = "あ".repeat(100) + ".mp3"
        val result = ZipNames.sanitizeFile(text)
        assertEquals("あ".repeat(result.removeSuffix(".mp3").length), result.removeSuffix(".mp3"))
        assertTrue(utf8Length(result) <= ZipNames.MAX_SEGMENT_BYTES)
    }

    @Test
    fun trailingSpacesAndDotsAreTrimmed() {
        assertEquals("abc.mp3", ZipNames.sanitizeFile("abc. . .mp3"))
        assertEquals("abc", ZipNames.sanitizeFile("abc..."))
        assertEquals("a b", ZipNames.sanitizeFile("  a b  "))
    }

    @Test
    fun windowsReservedNamesGetPrefixed() {
        assertEquals("_CON.mp3", ZipNames.sanitizeFile("CON.mp3"))
        assertEquals("_NUL", ZipNames.zipEntryPath("", "NUL"))
    }

    /** 目录名不拆扩展名：`ver1.0` 不能被当成后缀切走 */
    @Test
    fun directoryNameDoesNotSplitExtension() {
        assertEquals("RJ123_タイトル ver1.0", ZipNames.sanitizeDir("RJ123_タイトル ver1.0"))
    }

    @Test
    fun workDirNameFallsBackWhenSourceIdBlank() {
        assertEquals("work1699648_标题", ZipNames.workDirName("work1699648", "标题"))
        assertEquals("RJ01683949", ZipNames.workDirName("RJ01683949", null))
        assertEquals("RJ01683949", ZipNames.workDirName("RJ01683949", "   "))
    }

    @Test
    fun entryPathKeepsFolderStructure() {
        assertEquals("mp3/01_導入.mp3", ZipNames.zipEntryPath("mp3", "01_導入.mp3"))
        assertEquals("特典/画像/01.jpg", ZipNames.zipEntryPath("特典/画像", "01.jpg"))
        assertEquals("01.mp3", ZipNames.zipEntryPath("", "01.mp3"))
    }

    @Test
    fun duplicateNamesGetTildeSuffixInSameFolder() {
        val used = HashSet<String>()
        val first = ZipNames.unique("mp3/01.mp3", used)
        val second = ZipNames.unique("mp3/01.mp3", used)
        val third = ZipNames.unique("MP3/01.mp3", used) // 大小写不同也算撞名（Windows 不区分）

        assertEquals("mp3/01.mp3", first)
        assertEquals("mp3/01~2.mp3", second)
        assertEquals("MP3/01~3.mp3", third)
        assertFalse(used.isEmpty())
    }
}
