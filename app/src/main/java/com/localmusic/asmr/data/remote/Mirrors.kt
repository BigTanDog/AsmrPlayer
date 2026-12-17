package com.localmusic.asmr.data.remote

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 域名分流规则。
 *
 * **这是镜像改写的前提**：`MirrorFailoverInterceptor` 只应该改写"打到 API 线路"的请求。
 * 封面与音频流是 CDN 绝对地址，一旦被改写成 API 域就是 404——
 * 列表页看不出问题，在线播放会立刻炸。
 *
 * R23：开源版**不内置任何具体线路链接**。唯一的 API 域是 Retrofit 的占位 baseUrl
 * （[PLACEHOLDER_HOST]，RFC 2606 保留域，永远解析不到）与用户自己填写的线路。
 */
object Mirrors {

    /** Retrofit 占位 baseUrl 的 host：只用于让拦截器改写到用户填写的线路，绝不发起真实请求 */
    const val PLACEHOLDER_HOST = "placeholder.invalid"

    /** CDN（音频流与下载）—— 绝不改写、绝不限流 */
    private const val CDN_SUFFIX = "kiko-play-niptan.one"

    fun isApiHost(host: String, manualHost: String? = null): Boolean =
        host == PLACEHOLDER_HOST || (manualHost != null && host == manualHost)

    fun isCdnHost(host: String): Boolean = host.endsWith(CDN_SUFFIX, ignoreCase = true)

    /**
     * 封面、静态媒体与**媒体流**：走同一条 API 链路，但**不进限流队列**。
     *
     * 封面一页 20 张，排队会卡 5 秒（S4 结论）。
     * `/api/media/stream/` 是 S7 补进来的：它是图片节点与音频第三级候选的**唯一**取流入口，
     * 每张图排队 500ms 意味着"点开一张图等半秒起步"，下载也会被拖成龟速。
     * 这一条同时改善播放：换源时的第三级候选不再等限流。
     */
    fun isMediaPath(path: String): Boolean =
        path.startsWith("/api/cover/") ||
            path.startsWith("/api/static-media/") ||
            path.startsWith("/api/media/stream/")

    /** 需不需要做"镜像切换"：只对 API 域的请求做 */
    fun shouldMirror(url: HttpUrl, manualHost: String?): Boolean =
        isApiHost(url.host, manualHost) && !isCdnHost(url.host)

    /**
     * 这个请求失败时能不能换镜像重试（TDD §6.3）。
     *
     * 原本只有 GET 能重试。S8 登录（P3）暴露了一个洞：`POST /api/auth/me` 一旦碰上线路
     * 不通就直接失败，用户看到的是"账号或密码错误"——排查方向全错。
     *
     * 所以开一个**显式路径白名单**：只放登录这一个 POST。它在语义上是"查询我是谁"，
     * 重试不会产生副作用；而 `/api/review`、`/api/playlist/…` 这些写入接口**永远不重试**
     * （重放一次标记请求和重放一次登录请求，后果完全不同）。
     *
     * 注：这里不能写成通配符形式的路径注释——**Kotlin 的块注释可以嵌套**，
     * 注释里出现一个"斜杠+星号"会开一层新注释，把后面整段代码吞掉。
     */
    fun shouldRetry(method: String, url: HttpUrl, manualHost: String?): Boolean {
        if (!shouldMirror(url, manualHost)) return false
        return when (method) {
            "GET" -> true
            "POST" -> url.encodedPath.trimEnd('/') in RETRY_POST_PATHS
            else -> false
        }
    }

    /** 允许重试的 POST 路径。**别往里加写接口** */
    private val RETRY_POST_PATHS = setOf("/api/auth/me")

    /** 需不需要限流：API 域的非媒体请求才限 */
    fun shouldThrottle(url: HttpUrl, manualHost: String?): Boolean =
        shouldMirror(url, manualHost) && !isMediaPath(url.encodedPath)

    /**
     * 解析用户填的线路。域名与完整 URL 都接受，**这是唯一一处解析**——
     * 别处再写一遍 `"https://$it"` 就会出现 `https://https://...` 解析失败、
     * 手动指定被静默丢掉的情况。
     */
    fun parseManual(raw: String?): HttpUrl? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val withScheme = when {
            value.startsWith("https://", ignoreCase = true) -> value
            value.startsWith("http://", ignoreCase = true) -> value
            else -> "https://$value"
        }
        return withScheme.toHttpUrlOrNull()
    }

    /**
     * 校验并归一化用户输入：只接受 [parseManual] 能解析的地址，返回 trim 后的原文；
     * 空串或格式不对返回 null（不落盘、不绑定默认线路）。
     */
    fun normalizeManual(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (parseManual(value) != null) value else null
    }
}
