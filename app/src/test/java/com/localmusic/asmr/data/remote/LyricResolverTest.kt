package com.localmusic.asmr.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricResolverTest {

    private fun track(title: String, kind: TrackKind, folder: String = "mp3") = FlatTrack(
        title = title,
        hash = "1/$title",
        kind = kind,
        folderPath = folder,
        durationMs = 0,
        size = 0,
        streamUrl = null,
        lowQualityUrl = null,
    )

    @Test
    fun matchesFullNameVttFirst() {
        val audio = track("01.mp3", TrackKind.AUDIO)
        val all = listOf(
            audio,
            track("01.mp3.vtt", TrackKind.SUBTITLE),
            track("01.vtt", TrackKind.SUBTITLE),
        )
        assertEquals("01.mp3.vtt", LyricResolver.resolve(audio, all)?.title)
    }

    @Test
    fun fallsBackToStemThenLrc() {
        val audio = track("01.mp3", TrackKind.AUDIO)
        val all = listOf(audio, track("01.lrc", TrackKind.SUBTITLE))
        assertEquals("01.lrc", LyricResolver.resolve(audio, all)?.title)
    }

    @Test
    fun rejectsSubtitleInAnotherFolder() {
        val audio = track("01.mp3", TrackKind.AUDIO, folder = "mp3")
        val all = listOf(
            audio,
            track("01.mp3.vtt", TrackKind.SUBTITLE, folder = "特典/mp3"),
        )
        assertNull("跨目录同名不参与匹配", LyricResolver.resolve(audio, all))
    }

    @Test
    fun multipleChineseVariantsPreferChinese() {
        val hits = listOf(
            track("01.mp3.vtt", TrackKind.SUBTITLE),
            track("01.mp3.zh.vtt", TrackKind.SUBTITLE),
        )
        assertEquals("01.mp3.zh.vtt", LyricResolver.preferLanguage(hits).title)
    }

    @Test
    fun multipleWithoutLanguageMarkerPrefersPlain() {
        val hits = listOf(
            track("01.mp3.ja.vtt", TrackKind.SUBTITLE),
            track("01.mp3.vtt", TrackKind.SUBTITLE),
        )
        assertEquals("01.mp3.vtt", LyricResolver.preferLanguage(hits).title)
    }

    @Test
    fun noSubtitleAtAllReturnsNull() {
        val audio = track("01.mp3", TrackKind.AUDIO)
        assertNull(LyricResolver.resolve(audio, listOf(audio)))
    }
}
