package com.localmusic.asmr.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamUrlResolverTest {

    private fun track(
        streamUrl: String? = null,
        low: String? = null,
        hash: String? = null,
    ) = FlatTrack(
        title = "Tr1.mp3",
        hash = hash,
        kind = TrackKind.AUDIO,
        folderPath = "mp3",
        durationMs = 0,
        size = 0,
        streamUrl = streamUrl,
        lowQualityUrl = low,
    )

    private val resolver = StreamUrlResolver { "https://api.asmr.one" }

    @Test
    fun streamUrlComesFirst() {
        val urls = resolver.candidates(track(streamUrl = "https://cdn/a.mp3", low = "https://cdn/b.mp3", hash = "1/2"))
        assertEquals("https://cdn/a.mp3", urls.first())
    }

    @Test
    fun fallsBackToLowQualityThenHash() {
        val urls = resolver.candidates(track(low = "https://cdn/low.mp3", hash = "1/2"))
        assertEquals(listOf("https://cdn/low.mp3", "https://api.asmr.one/api/media/stream/1/2"), urls)
    }

    @Test
    fun hashWithSlashBecomesTwoPathSegments() {
        val urls = resolver.candidates(track(hash = "243448/51934"))
        assertEquals("https://api.asmr.one/api/media/stream/243448/51934", urls.single())
    }

    @Test
    fun hashSegmentsArePercentEncodedButSlashKept() {
        val urls = resolver.candidates(track(hash = "243448/特典 1.mp3"))
        val only = urls.single()
        assertTrue("斜杠必须保留为路径分隔符", only.contains("/api/media/stream/243448/"))
        assertTrue("空格与中文要编码", !only.contains(" "))
    }

    @Test
    fun noSourceAtAllYieldsEmpty() {
        assertTrue(resolver.candidates(track()).isEmpty())
    }

    @Test
    fun invalidBaseUrlDropsOnlyTheHashCandidate() {
        val broken = StreamUrlResolver { "not a url" }
        val urls = broken.candidates(track(streamUrl = "https://cdn/a.mp3", hash = "1/2"))
        assertEquals(listOf("https://cdn/a.mp3"), urls)
    }

    @Test
    fun duplicatesAreCollapsed() {
        val same = "https://cdn/a.mp3"
        val urls = resolver.candidates(track(streamUrl = same, low = same))
        assertEquals(1, urls.size)
    }
}
