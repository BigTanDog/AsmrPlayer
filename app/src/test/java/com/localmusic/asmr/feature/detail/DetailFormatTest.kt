package com.localmusic.asmr.feature.detail

import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.data.remote.TrackKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归测试：详情页的格式化分组（R3 反馈 #3 / PRD FR-D5）。
 *
 * 之前是写死的「音轨 / 字幕 / 图片」三颗 chip，mp3 与 wav 挤在同一颗里，
 * 用户没法按格式挑。规则：按**扩展名**分组，顺序照 PRD §6.1。
 */
class DetailFormatTest {

    private fun track(
        title: String,
        kind: TrackKind,
        folder: String = "",
    ) = FlatTrack(
        title = title,
        hash = "h",
        kind = kind,
        folderPath = folder,
        durationMs = 1000L,
        size = 10L,
        streamUrl = null,
        lowQualityUrl = null,
    )

    @Test
    fun `mp3 与 wav 是两个组`() {
        assertEquals(DetailGroup.MP3, DetailFormat.groupOf(track("01.mp3", TrackKind.AUDIO)))
        assertEquals(DetailGroup.WAV, DetailFormat.groupOf(track("01.WAV", TrackKind.AUDIO)))
    }

    @Test
    fun `其他音频格式归到 OTHER_AUDIO`() {
        listOf("01.flac", "01.m4a", "01.ogg", "01.opus").forEach { name ->
            assertEquals(name, DetailGroup.OTHER_AUDIO, DetailFormat.groupOf(track(name, TrackKind.AUDIO)))
        }
    }

    @Test
    fun `混放目录里同一层也能按扩展名分开`() {
        val tracks = listOf(
            track("01.mp3", TrackKind.AUDIO),
            track("01.wav", TrackKind.AUDIO),
            track("01.lrc", TrackKind.SUBTITLE),
            track("cover.jpg", TrackKind.IMAGE),
        )
        assertEquals(listOf(DetailGroup.MP3, DetailGroup.WAV, DetailGroup.SUBTITLE, DetailGroup.IMAGE), DetailFormat.groups(tracks))
        assertEquals(1, DetailFormat.tracksOf(tracks, DetailGroup.MP3).size)
        assertEquals(1, DetailFormat.tracksOf(tracks, DetailGroup.WAV).size)
    }

    @Test
    fun `组顺序照 PRD 的格式优先级`() {
        val tracks = listOf(
            track("cover.jpg", TrackKind.IMAGE),
            track("01.wav", TrackKind.AUDIO),
            track("01.mp3", TrackKind.AUDIO),
            track("preview.mp4", TrackKind.VIDEO),
            track("01.lrc", TrackKind.SUBTITLE),
        )
        assertEquals(
            listOf(DetailGroup.MP3, DetailGroup.WAV, DetailGroup.VIDEO, DetailGroup.SUBTITLE, DetailGroup.IMAGE),
            DetailFormat.groups(tracks),
        )
        assertEquals(DetailGroup.MP3, DetailFormat.defaultGroup(tracks))
    }

    @Test
    fun `只有 MP4 时默认选中 MP4 且不可播放`() {
        val tracks = listOf(track("preview.mp4", TrackKind.VIDEO))
        assertEquals(DetailGroup.VIDEO, DetailFormat.defaultGroup(tracks))
        assertFalse(DetailFormat.isPlayableGroup(DetailGroup.VIDEO))
        assertTrue(DetailFormat.isPlayableGroup(DetailGroup.MP3))
    }

    @Test
    fun `txt 台本与 pdf 不进详情页`() {
        assertNull(DetailFormat.groupOf(track("台本.txt", TrackKind.OTHER)))
        assertNull(DetailFormat.groupOf(track("说明.pdf", TrackKind.OTHER)))
        assertEquals(emptyList<DetailGroup>(), DetailFormat.groups(listOf(track("台本.txt", TrackKind.OTHER))))
        assertNull(DetailFormat.defaultGroup(emptyList()))
    }
}
