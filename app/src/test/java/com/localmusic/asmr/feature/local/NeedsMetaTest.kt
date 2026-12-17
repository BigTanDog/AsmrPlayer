package com.localmusic.asmr.feature.local

import com.localmusic.asmr.data.local.LocalEntry
import com.localmusic.asmr.data.local.MediaKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归测试：行内元数据补算的触发条件（R3 反馈 #4 / #5）。
 *
 * 封面是这一轮新加的补算项。漏掉它，列表上永远是字符占位，永远不会去取图；
 * 反过来把 IMAGE 也算成"什么都缺"，会让图片行被反复排队。
 */
class NeedsMetaTest {

    @Test
    fun `文件夹缺封面也要补算`() {
        val ready = LocalEntry(docId = "1", name = "作品", kind = MediaKind.FOLDER, childCount = 3, totalSizeBytes = 100L)
        assertTrue(needsMeta(ready))
        assertFalse(needsMeta(ready.copy(coverUri = "content://cover")))
    }

    @Test
    fun `音频缺时长或缺封面都要补算`() {
        val audio = LocalEntry(docId = "2", name = "01.mp3", kind = MediaKind.AUDIO)
        assertTrue(needsMeta(audio))
        assertTrue(needsMeta(audio.copy(durationMs = 1000L)))
        assertTrue(needsMeta(audio.copy(coverUri = "content://cover")))
        assertFalse(needsMeta(audio.copy(durationMs = 1000L, coverUri = "content://cover")))
    }

    @Test
    fun `图片行只要拿到缩略图就够了`() {
        val image = LocalEntry(docId = "3", name = "cover.jpg", kind = MediaKind.IMAGE)
        assertTrue(needsMeta(image))
        assertFalse(needsMeta(image.copy(coverUri = "content://image")))
    }

    @Test
    fun `字幕与压缩包不补算`() {
        assertFalse(needsMeta(LocalEntry(docId = "4", name = "01.lrc", kind = MediaKind.SUBTITLE)))
        assertFalse(needsMeta(LocalEntry(docId = "5", name = "a.zip", kind = MediaKind.ARCHIVE)))
    }
}
