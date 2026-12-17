package com.localmusic.asmr.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 域名分流是**镜像改写的前提**：CDN 与封面一旦被改写到 API 域就是 404。
 * 列表页看不出问题（封面恰好在 API 域），在线播放会立刻炸。
 *
 * R23：开源版不内置任何具体线路，唯一的 API 域是 Retrofit 占位域名与用户自己填写的线路。
 */
class MirrorsTest {

    private val placeholderUrl = "https://${Mirrors.PLACEHOLDER_HOST}"

    @Test
    fun noBuiltInLineHosts() {
        assertTrue("占位域名要能被识别为 API 域（供拦截器改写）", Mirrors.isApiHost(Mirrors.PLACEHOLDER_HOST))
        assertFalse("不内置任何具体线路", Mirrors.isApiHost("api.asmr.one"))
        assertFalse("不内置任何具体线路", Mirrors.isApiHost("api.asmr-100.com"))
        assertFalse(Mirrors.isApiHost("raw.kiko-play-niptan.one"))
    }

    @Test
    fun manualHostCountsAsApiHost() {
        assertTrue(Mirrors.isApiHost("my.mirror.dev", manualHost = "my.mirror.dev"))
        assertFalse(Mirrors.isApiHost("my.mirror.dev"))
    }

    @Test
    fun cdnHostIsRecognised() {
        assertTrue(Mirrors.isCdnHost("raw.kiko-play-niptan.one"))
        assertTrue(Mirrors.isCdnHost("cdn.KIKO-PLAY-NIPTAN.one"))
        assertFalse(Mirrors.isCdnHost("api.asmr.one"))
    }

    @Test
    fun coverPathIsMedia() {
        assertTrue(Mirrors.isMediaPath("/api/cover/1699648.jpg"))
        assertTrue(Mirrors.isMediaPath("/api/static-media/x.png"))
        assertFalse(Mirrors.isMediaPath("/api/works"))
        assertFalse(Mirrors.isMediaPath("/api/work/1699648"))
    }

    /**
     * 媒体流必须放行限流（S7）：图片节点没有 `mediaStreamUrl`，只能走 `/api/media/stream/{hash}`。
     * 每张图排队 500ms 的话，"点开一张图"要等半秒起步，下载更慢。
     */
    @Test
    fun mediaStreamIsMediaPath() {
        assertTrue(Mirrors.isMediaPath("/api/media/stream/243448/51934"))
        val stream = "$placeholderUrl/api/media/stream/243448/51934".toHttpUrl()
        assertFalse(Mirrors.shouldThrottle(stream, manualHost = null))
        // 仍然要被镜像改写：它落在 API 域上
        assertTrue(Mirrors.shouldMirror(stream, manualHost = null))
    }

    @Test
    fun mirrorOnlyAppliesToApiHost() {
        val api = "$placeholderUrl/api/works".toHttpUrl()
        val cdn = "https://raw.kiko-play-niptan.one/media/stream/1/2.mp3".toHttpUrl()

        assertTrue(Mirrors.shouldMirror(api, manualHost = null))
        assertFalse("CDN 绝对地址不能被改写", Mirrors.shouldMirror(cdn, manualHost = null))
    }

    @Test
    fun coverIsNotThrottled() {
        val cover = "$placeholderUrl/api/cover/1699648.jpg".toHttpUrl()
        val works = "$placeholderUrl/api/works?page=1".toHttpUrl()

        assertFalse("一页 20 张封面排队会卡 5 秒", Mirrors.shouldThrottle(cover, manualHost = null))
        assertTrue(Mirrors.shouldThrottle(works, manualHost = null))
    }

    @Test
    fun parseManualAcceptsBothForms() {
        assertEquals("line.example.com", Mirrors.parseManual("line.example.com")?.host)
        assertEquals("line.example.com", Mirrors.parseManual("https://line.example.com")?.host)
        assertEquals("line.example.com", Mirrors.parseManual("  https://line.example.com  ")?.host)
        assertEquals("https", Mirrors.parseManual("line.example.com")?.scheme)
    }

    @Test
    fun parseManualRejectsEmptyAndGarbage() {
        assertNull(Mirrors.parseManual(null))
        assertNull(Mirrors.parseManual("   "))
        assertNull(Mirrors.parseManual("http://"))
        assertNull(Mirrors.parseManual("ht tp://x"))
    }

    @Test
    fun normalizeManualTrimsAndRejectsInvalid() {
        assertEquals("line.example.com", Mirrors.normalizeManual("  line.example.com  "))
        assertEquals("https://line.example.com", Mirrors.normalizeManual("https://line.example.com"))
        assertNull(Mirrors.normalizeManual(null))
        assertNull(Mirrors.normalizeManual("   "))
        assertNull(Mirrors.normalizeManual("ht tp://x"))
    }
}
