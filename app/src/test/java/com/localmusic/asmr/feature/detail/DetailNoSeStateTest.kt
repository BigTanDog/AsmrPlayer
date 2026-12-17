package com.localmusic.asmr.feature.detail

import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.data.remote.TrackKind
import com.localmusic.asmr.data.remote.dto.WorkDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 详情页「隐藏无效果音音频」的数据口径（R19）。
 *
 * 这个开关必须**只有一处生效**（`DetailUiState.shownTracks`）：
 * chip 上的数字、行、播放队列、下载清单都读它，否则会出现
 * "列表里看不见 / 点下一首却播到了 / zip 里还有它"这种前后不一致。
 */
class DetailNoSeStateTest {

    private fun audio(title: String, folder: String) = FlatTrack(
        title = title,
        hash = "h-$folder-$title",
        kind = TrackKind.AUDIO,
        folderPath = folder,
        durationMs = 1000L,
        size = 10L,
        streamUrl = null,
        lowQualityUrl = null,
    )

    private fun sub(title: String, folder: String) = FlatTrack(
        title = title,
        hash = "s-$title",
        kind = TrackKind.SUBTITLE,
        folderPath = folder,
        durationMs = 0L,
        size = 10L,
        streamUrl = null,
        lowQualityUrl = null,
    )

    /** 典型的"两套并存"结构：`MP3` 有 SE，`MP3_无SE` 没有 */
    private val bothCopies = listOf(
        audio("01.mp3", "MP3"),
        audio("02.mp3", "MP3"),
        audio("01-noSE.mp3", "MP3_无SE"),
        audio("02-noSE.mp3", "MP3_无SE"),
        sub("01.mp3.vtt", "MP3"),
    )

    @Test
    fun `默认不隐藏，只靠行尾标签区分`() {
        val state = DetailUiState(work = WorkDto(), tracks = bothCopies, group = DetailGroup.MP3)
        assertEquals(4, state.countOf(DetailGroup.MP3))
        assertEquals(0, state.hiddenNoSeCount)
        assertEquals(4, state.visible.size)
    }

    @Test
    fun `打开开关后组内条数与行数一起减少`() {
        val state = DetailUiState(
            work = WorkDto(),
            tracks = bothCopies,
            group = DetailGroup.MP3,
            hideNoSe = true,
        )
        assertEquals(2, state.countOf(DetailGroup.MP3))
        assertEquals(2, state.hiddenNoSeCount)
        assertEquals(listOf("01.mp3", "02.mp3"), state.visible.map { it.title })
    }

    @Test
    fun `字幕不参与隐藏`() {
        val state = DetailUiState(
            work = WorkDto(),
            tracks = bothCopies,
            group = DetailGroup.MP3,
            hideNoSe = true,
        )
        // 字幕组仍按原样存在——用户 2026-11-21："字幕行先不管"
        assertTrue(DetailGroup.SUBTITLE in state.groups)
        assertEquals(1, state.countOf(DetailGroup.SUBTITLE))
    }

    @Test
    fun `某个格式只有无SE 版时，当前 chip 回落到还存在的组`() {
        val tracks = listOf(
            audio("01-noSE.mp3", "MP3_無SE"),
            audio("01.wav", "WAV"),
        )
        val before = DetailUiState(work = WorkDto(), tracks = tracks, group = DetailGroup.MP3)
        assertEquals("不隐藏时 MP3 本来存在", DetailGroup.MP3, before.group)

        val after = before.copy(hideNoSe = true).reconciled()
        assertEquals("MP3 被隐藏后要落到 WAV，不能停在空组", DetailGroup.WAV, after.group)
    }

    @Test
    fun `当前 chip 还在时 reconciled 不动它`() {
        val state = DetailUiState(work = WorkDto(), tracks = bothCopies, group = DetailGroup.MP3)
            .copy(hideNoSe = true)
        val after = state.reconciled()
        assertEquals(DetailGroup.MP3, after.group)
        assertEquals(state, after)
    }

    @Test
    fun `整个作品只有无SE 版时分组会空掉，需要回落而不是停在旧组`() {
        val noSeOnly = listOf(
            audio("01-noSE.mp3", "MP3_無SE"),
            audio("01-noSE.wav", "WAV_無SE"),
        )
        val state = DetailUiState(
            work = WorkDto(),
            tracks = noSeOnly,
            group = DetailGroup.MP3,
            hideNoSe = true,
        )
        assertEquals(emptyList<DetailGroup>(), state.groups)
        assertNull(state.groups.firstOrNull())
        assertEquals(0, state.visible.size)
    }
}
