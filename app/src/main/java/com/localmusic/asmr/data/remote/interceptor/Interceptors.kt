package com.localmusic.asmr.data.remote.interceptor

import com.localmusic.asmr.data.remote.MirrorRouter
import com.localmusic.asmr.data.remote.Mirrors
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.random.Random

/**
 * asmr.one 前端用的头。实测不带 Referer 也能通，但零成本，防日后收紧（TDD §4.2）。
 *
 * **CDN 不放这些头**：音频流是第三方 CDN，加了反而是噪声，也可能触发它的防盗链。
 */
class HeaderPolicyInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (Mirrors.isCdnHost(original.url.host)) {
            return chain.proceed(original)
        }
        val request = original.newBuilder()
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9,ja;q=0.8")
            .header("Referer", "https://asmr.one/")
            .header("Origin", "https://asmr.one")
            .build()
        return chain.proceed(request)
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}

/**
 * 限流（TDD §6.6）：**≤2 QPS + 0–200ms 抖动**，且**放行封面与静态媒体**。
 *
 * 早期实现是"全局锁 + 250ms 一刀切"，三个问题：
 * 1. 250ms 是 4 QPS，比约定快一倍；
 * 2. 没有抖动，多个并发请求会以固定节奏撞上去；
 * 3. 封面也被排队 —— 一页 20 张要串行 5 秒，S4 的音频流还会更惨。
 */
class ThrottleInterceptor(
    private val router: MirrorRouter,
    private val minIntervalMs: Long = 500L,
    private val jitterMs: Long = 200L,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : Interceptor {

    private val lock = Any()
    private var lastAt = 0L

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // 没有配置线路时不限流也不等待：紧接着的 MirrorFailoverInterceptor 会直接失败，不会发请求
        if (router.override == null) return chain.proceed(request)
        // 只管 API 域的非媒体请求：封面、静态媒体、CDN 一律不进队列
        if (!Mirrors.shouldThrottle(request.url, router.override?.host)) {
            return chain.proceed(request)
        }

        synchronized(lock) {
            val gap = minIntervalMs + if (jitterMs > 0) Random.nextLong(jitterMs + 1) else 0L
            val wait = gap - (clock() - lastAt)
            if (wait > 0) {
                try {
                    Thread.sleep(wait)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            lastAt = clock()
        }
        return chain.proceed(request)
    }
}

/**
 * 镜像失败切换（TDD §6.3）。
 *
 * 五条硬约束：
 * 1. **只改写 API 域的请求**。CDN 与封面的绝对地址必须原样放行，否则在线播放一律 404；
 * 2. 被丢弃的 `Response` 必须 `close()`，否则连接池耗尽，症状是"用一会儿全部超时"；
 * 3. 普通 4xx 不换镜像（换了也是 4xx），直接返回；
 * 4. **429 要换**：那是"这条线路被限了"，换一条就能过；
 * 5. 回调必须用 [MirrorRouter.order] 带出的**原始下标**。
 *
 * 哪些能重试由 [Mirrors.shouldRetry] 决定：GET 一律可以；POST 只有 `/api/auth/me`（S8）。
 * 写接口（`PUT/DELETE /api/review`）**永远不重试**——重放一次标记请求与重放一次登录请求，后果完全不同。
 */
class MirrorFailoverInterceptor(
    private val router: MirrorRouter,
    private val retryDelayMs: Long = 80L,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        // R23：未配置线路时直接失败，绝不把请求发到占位域名或任何内置域名上（零网络请求）
        val manual = router.override ?: throw IOException("no mirror line configured")

        if (!Mirrors.shouldRetry(original.method, original.url, manual.host)) {
            // 不重试的请求（写接口等）：API 域仍要改写到当前线路，只尝试一次；CDN 原样放行
            if (!Mirrors.shouldMirror(original.url, manual.host)) return chain.proceed(original)
            return chain.proceed(rewrite(original, manual))
        }

        var lastError: IOException? = null
        val candidates = router.order()

        candidates.forEachIndexed { position, entry ->
            if (position > 0) {
                try {
                    Thread.sleep(retryDelayMs * position)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }

            val rewritten = rewrite(original, entry.url)

            try {
                val response = chain.proceed(rewritten)
                when {
                    response.isSuccessful -> {
                        router.onSuccess(entry.index)
                        return response
                    }
                    response.code == 429 || response.code >= 500 -> {
                        response.close()
                        router.onFailure(entry.index)
                    }
                    else -> {
                        router.onSuccess(entry.index)   // 4xx 换镜像也没用
                        return response
                    }
                }
            } catch (e: IOException) {
                lastError = e
                router.onFailure(entry.index)
            }
        }

        throw lastError ?: IOException("all mirrors failed")
    }

    private fun rewrite(original: Request, target: HttpUrl): Request =
        original.newBuilder()
            .url(
                original.url.newBuilder()
                    .scheme(target.scheme)
                    .host(target.host)
                    .port(target.port)
                    .build()
            )
            .build()
}
