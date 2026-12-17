package com.localmusic.asmr.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 哪些请求可以换镜像重试（S8 登录暴露的洞）。
 *
 * 原实现只放行 GET，于是 `POST /api/auth/me` 一旦碰上线路不通就直接失败，
 * 用户看到的是"账号或密码错误"——排查方向全错。现在开了一个**只含登录**的白名单。
 *
 * 这个测试存在的意义是把白名单钉死：以后有人往里加写接口，用例立刻红。
 * R23 起 API 域只剩占位域名与用户填写的线路。
 */
class MirrorsRetryTest {

    private fun url(path: String) = "https://${Mirrors.PLACEHOLDER_HOST}$path".toHttpUrl()

    @Test
    fun getRetriesOnApiHost() {
        assertTrue(Mirrors.shouldRetry("GET", url("/api/works"), manualHost = null))
        assertTrue(Mirrors.shouldRetry("GET", url("/api/review"), manualHost = null))
    }

    @Test
    fun loginPostRetries() {
        assertTrue(
            "登录是查询语义（问'我是谁'），重试安全；不放行会让登录在单线路故障时直接失败",
            Mirrors.shouldRetry("POST", url("/api/auth/me"), manualHost = null),
        )
        // 末尾带斜杠也算同一条路径，别因为写法差异让白名单失效
        assertTrue(Mirrors.shouldRetry("POST", url("/api/auth/me/"), manualHost = null))
    }

    @Test
    fun writePostNeverRetries() {
        assertFalse(
            "重放一次标记请求与重放一次登录请求后果完全不同",
            Mirrors.shouldRetry("POST", url("/api/playlist/create-playlist"), manualHost = null),
        )
        assertFalse(Mirrors.shouldRetry("POST", url("/api/playlist/add-works-to-playlist"), manualHost = null))
        assertFalse(Mirrors.shouldRetry("POST", url("/api/auth/reg"), manualHost = null))
    }

    @Test
    fun putAndDeleteNeverRetry() {
        assertFalse(Mirrors.shouldRetry("PUT", url("/api/review"), manualHost = null))
        assertFalse(Mirrors.shouldRetry("DELETE", url("/api/review"), manualHost = null))
    }

    @Test
    fun cdnNeverRetries() {
        val cdn = "https://raw.kiko-play-niptan.one/media/stream/1/2.mp3".toHttpUrl()
        assertFalse("CDN 是绝对地址，改写就是 404", Mirrors.shouldRetry("GET", cdn, manualHost = null))
        assertFalse(Mirrors.shouldRetry("POST", cdn, manualHost = null))
    }

    @Test
    fun manualHostStillRetries() {
        val manual = "https://my.mirror.dev/api/auth/me".toHttpUrl()
        assertTrue(Mirrors.shouldRetry("POST", manual, manualHost = "my.mirror.dev"))
        assertFalse("没在手动线路里配置过就不该重试", Mirrors.shouldRetry("POST", manual, manualHost = null))
    }

    @Test
    fun oldBuiltInHostNoLongerRetries() {
        val old = "https://api.asmr.one/api/works".toHttpUrl()
        assertFalse("R23 起不内置任何具体线路", Mirrors.shouldRetry("GET", old, manualHost = null))
    }
}
