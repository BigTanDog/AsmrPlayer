package com.localmusic.asmr.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 排序与过滤是列表的第一观感，且错了很难一眼看出来（`01 10 2` 看着也像"有序"），
 * 所以单独覆盖（决定 001 复盘：这段逻辑原来埋在 ViewModel 里根本测不到）。
 */
class LocalSortTest {

    private fun entry(name: String, kind: MediaKind) = LocalEntry(docId = name, name = name, kind = kind)

    @Test
    fun foldersComeBeforeFiles() {
        val input = listOf(
            entry("01_導入.wav", MediaKind.AUDIO),
            entry("特典", MediaKind.FOLDER),
            entry("RJ0001_x.zip", MediaKind.ARCHIVE),
        )
        val sorted = sortEntries(input)
        assertEquals(MediaKind.FOLDER, sorted.first().kind)
    }

    @Test
    fun withinGroupUsesNaturalOrder() {
        val input = listOf(
            entry("10_本編.wav", MediaKind.AUDIO),
            entry("2_導入.wav", MediaKind.AUDIO),
            entry("1_説明.wav", MediaKind.AUDIO),
        )
        assertEquals(
            listOf("1_説明.wav", "2_導入.wav", "10_本編.wav"),
            sortEntries(input).map { it.name },
        )
    }

    @Test
    fun foldersAndFilesAreSortedIndependently() {
        val input = listOf(
            entry("10_ファイル.wav", MediaKind.AUDIO),
            entry("02_フォルダ", MediaKind.FOLDER),
            entry("01_ファイル.wav", MediaKind.AUDIO),
            entry("01_フォルダ", MediaKind.FOLDER),
        )
        assertEquals(
            listOf("01_フォルダ", "02_フォルダ", "01_ファイル.wav", "10_ファイル.wav"),
            sortEntries(input).map { it.name },
        )
    }

    @Test
    fun unknownKindsAreFilteredOut() {
        val input = listOf(
            entry("cover.jpg", MediaKind.IMAGE),
            entry("台本.txt", MediaKind.OTHER),
            entry(".nomedia", MediaKind.OTHER),
            entry("01.wav", MediaKind.AUDIO),
        )
        val visible = visibleEntries(input).map { it.name }
        assertEquals(listOf("cover.jpg", "01.wav"), visible)
    }

    @Test
    fun imageAndSubtitleStayVisible() {
        // 图片/字幕是作品目录里的真实内容，藏起来反而让人以为目录是空的
        val input = listOf(
            entry("cover.jpg", MediaKind.IMAGE),
            entry("01.wav.vtt", MediaKind.SUBTITLE),
        )
        assertEquals(2, visibleEntries(input).size)
    }
}
