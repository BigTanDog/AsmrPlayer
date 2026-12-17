package com.localmusic.asmr.data.remote.interceptor

import okhttp3.Interceptor
import okhttp3.Response

/**
 * 给 API 域挂 `Authorization: Bearer`，并在 401/419 时通知上层降级（TDD §6.9.4 / §6.9.5）。
 *
 * **必须挂在拦截器链最内层**（`RemoteModule` 里排在 `HeaderPolicyInterceptor` 之后）：
 * `MirrorFailoverInterceptor` 每次重试都会改写 host 后再次 `chain.proceed`，
 * 只有内层的拦截器才会在**每一次尝试**时重新计算"这个 host 该不该带 token"。
 *
 * 两个由纯函数承担的判断（见 [AuthHeaders] / [AuthFailure]）：
 * - 带不带：只有 API 域带，媒体域一律不带；
 * - 失效不失效：只有"这次确实带了 token 且 401/419"才算，403 绝不算。
 *
 * **不在这里清库**：`intercept` 是同步的，落盘要挂起。这里只调 [onExpired]，
 * 由 `AuthStore` 在自己的作用域里同步抹内存 + 异步清库。
 */
class AuthInterceptor(
    private val tokenProvider: () -> String?,
    private val onExpired: () -> Unit,
    private val manualHostProvider: () -> String? = { null },
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = tokenProvider()
        val attach = AuthHeaders.shouldAttach(original.url.host, manualHostProvider(), token)

        val request = if (attach && token != null) {
            original.newBuilder().header("Authorization", "Bearer $token").build()
        } else {
            original
        }

        val response = chain.proceed(request)
        if (AuthFailure.decide(response.code, attach) == AuthFailureAction.EXPIRE) {
            onExpired()
        }
        return response
    }
}
