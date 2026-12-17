package com.localmusic.asmr.data.remote

import com.localmusic.asmr.core.lyric.LyricsCache
import com.localmusic.asmr.playback.PlaybackIds
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归测试：**重启 App 之后在线字幕要能自己补回来**（R11）。
 *
 * 用户 2026-11-06 反馈：播带中文字幕的在线音频 → 后台退出 → 重进 → 点迷你条继续播，
 * 音频正常、字幕却是「暂无歌词」。根因是字幕装载挂在 `DetailViewModel` 上，
 * 重启后详情页不存在，队列是从快照装回来的，没人再去取字幕。
 *
 * 这里守的是新入口的行为：只有 `asmr:{workId}/{fileId}` 时也能把词配回来；
 * 并且**没有字幕 / 不是这个作品**这两种情况不能被当成"取到了"。
 */
class RemoteLyricsLoaderTest {

    private val resolver = StreamUrlResolver { "https://api.asmr.one" }

    private fun audio(title: String, hash: String, folder: String = "mp3") = FlatTrack(
        title = title,
        hash = hash,
        kind = TrackKind.AUDIO,
        folderPath = folder,
        durationMs = 0L,
        size = 0L,
        streamUrl = null,
        lowQualityUrl = null,
    )

    private fun subtitle(title: String, hash: String, folder: String = "mp3") = FlatTrack(
        title = title,
        hash = hash,
        kind = TrackKind.SUBTITLE,
        folderPath = folder,
        durationMs = 0L,
        size = 0L,
        // 字幕走 api/media/stream（实测没有 CDN 直链），这里只验证"有地址可抓"
        streamUrl = "https://api.asmr.one/api/media/stream/$hash",
        lowQualityUrl = null,
    )

    /** 真机上带字幕的作品基本都是 .vtt（`LyricResolver` 也优先配 vtt） */
    private val vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:02.500\n第一句\n\n00:00:02.500 --> 00:00:04.000\n第二句\n"

    @Test
    fun `只给 workId 时按 hash 反查并装载字幕`() = runTest {
        val cache = LyricsCache()
        var fetchedUrl: String? = null
        val loader = RemoteLyricsLoader(
            resolver = resolver,
            lyrics = cache,
            fetchSubtitle = { url -> fetchedUrl = url; vtt },
            // 重启后的真实形状：手上只有 workId，音轨树要靠接口重新拉
            fetchTracks = { id ->
                if (id == 1699648L) {
                    listOf(audio("01.mp3", "1699648/1"), subtitle("01.mp3.vtt", "1699648/2"))
                } else {
                    null
                }
            },
        )

        val loaded = loader.load(1699648L, listOf("1699648/1"))

        assertEquals("抓到一条词才算数", 1, loaded)
        assertEquals(2, cache.lines.value[PlaybackIds.remote("1699648/1")]?.size)
        assertTrue("字幕请求必须打到这条字幕节点上", fetchedUrl!!.endsWith("/1699648/2"))
    }

    @Test
    fun `作品没有字幕的音轨要写空表占位`() = runTest {
        val cache = LyricsCache()
        val loader = RemoteLyricsLoader(
            resolver = resolver,
            lyrics = cache,
            fetchSubtitle = { vtt },
            fetchTracks = { listOf(audio("02.mp3", "1699648/3")) },
        )

        assertEquals(0, loader.load(1699648L, listOf("1699648/3")))
        // 占位而不是"什么都不写"：否则上一首的词会粘在这一首上
        val mediaId = PlaybackIds.remote("1699648/3")
        assertTrue("没有字幕也要占位（空表）", cache.lines.value.containsKey(mediaId))
        assertTrue(cache.lines.value.getValue(mediaId).isEmpty())
    }

    @Test
    fun `已经缓存过的条目不再重复抓`() = runTest {
        val cache = LyricsCache()
        var fetchCount = 0
        val loader = RemoteLyricsLoader(
            resolver = resolver,
            lyrics = cache,
            fetchSubtitle = { fetchCount++; vtt },
            fetchTracks = { listOf(audio("01.mp3", "1699648/1"), subtitle("01.mp3.vtt", "1699648/2")) },
        )

        loader.load(1699648L, listOf("1699648/1"))
        loader.load(1699648L, listOf("1699648/1"))

        assertEquals(1, fetchCount)
    }

    @Test
    fun `手上的音轨树直接用 不再请求接口`() = runTest {
        val cache = LyricsCache()
        var trackCalls = 0
        val loader = RemoteLyricsLoader(
            resolver = resolver,
            lyrics = cache,
            fetchSubtitle = { vtt },
            fetchTracks = { trackCalls++; null },
        )

        loader.load(
            workId = 1699648L,
            hashes = listOf("1699648/1"),
            knownTracks = listOf(audio("01.mp3", "1699648/1"), subtitle("01.mp3.vtt", "1699648/2")),
        )

        assertEquals("详情页已经拉过 /api/tracks，不能再打一次", 0, trackCalls)
        assertEquals(2, cache.lines.value[PlaybackIds.remote("1699648/1")]?.size)
    }

    @Test
    fun `音轨树拉不到时不能把条目记成没有字幕`() = runTest {
        val cache = LyricsCache()
        val loader = RemoteLyricsLoader(
            resolver = resolver,
            lyrics = cache,
            fetchSubtitle = { vtt },
            fetchTracks = { null },
        )

        assertEquals(0, loader.load(1699648L, listOf("1699648/1")))
        assertNull("失败不写空表，下次还要能重试", cache.lines.value[PlaybackIds.remote("1699648/1")])
    }

    @Test
    fun `不是这个作品的 hash 直接跳过`() = runTest {
        val cache = LyricsCache()
        val loader = RemoteLyricsLoader(
            resolver = resolver,
            lyrics = cache,
            fetchSubtitle = { vtt },
            fetchTracks = { listOf(audio("01.mp3", "1699648/1")) },
        )

        assertEquals(0, loader.load(1699648L, listOf("999/7")))
        assertNull(cache.lines.value[PlaybackIds.remote("999/7")])
    }

    @Test
    fun `详情页先写入音轨树后 播放器路径不再请求接口`() = runTest {
        val cache = LyricsCache()
        var trackCalls = 0
        val loader = RemoteLyricsLoader(
            resolver = resolver,
            lyrics = cache,
            fetchSubtitle = { vtt },
            fetchTracks = { trackCalls++; null },
        )
        val tracks = listOf(audio("01.mp3", "1699648/1"), subtitle("01.mp3.vtt", "1699648/2"))

        // 详情页在点播那一瞬同步写入（不挂起），模拟播放器侧的同刻触发
        loader.remember(1699648L, tracks)
        loader.load(1699648L, listOf("1699648/1"))

        assertEquals("另一条路径必须命中缓存，不能再拉一次 /api/tracks", 0, trackCalls)
        assertEquals(2, cache.lines.value[PlaybackIds.remote("1699648/1")]?.size)
    }

    @Test
    fun `workId 非法时一次都不请求`() = runTest {
        val cache = LyricsCache()
        var trackCalls = 0
        val loader = RemoteLyricsLoader(
            resolver = resolver,
            lyrics = cache,
            fetchSubtitle = { vtt },
            fetchTracks = { trackCalls++; emptyList() },
        )

        assertEquals(0, loader.load(0L, listOf("1699648/1")))
        assertEquals(0, loader.load(1699648L, emptyList()))
        assertEquals(0, trackCalls)
    }
}
