package com.localmusic.asmr.data.remote.interceptor

import com.localmusic.asmr.data.remote.Mirrors

/**
 * `Authorization` 的附加规则（TDD §6.9.4）。纯函数，可 JVM 单测。
 *
 * 只有一条红线，但它决定凭据会不会泄漏：**绝不把 Authorization 发给媒体域**
 * （`*.kiko-play-niptan.one`）。那是第三方 CDN，不是 asmr.one 的服务器；
 * 把 token 递给它既是越权、也是凭据泄漏最大的口子。
 */
internal object AuthHeaders {

    fun shouldAttach(host: String, manualHost: String?, token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        if (Mirrors.isCdnHost(host)) return false
        return Mirrors.isApiHost(host, manualHost)
    }
}

/** token 该不该被判定为失效 */
internal enum class AuthFailureAction {
    NONE,

    /** 清 token、降级匿名、设置页给一行提示 */
    EXPIRE,
}

/**
 * 401 / 419 / 403 到底算不算"我的登录失效"（TDD §6.9.5 + R2 审阅 ②）。
 *
 * 三条判据缺一不可：
 * 1. **只有 401 / 419 才是登录态问题**。403 是 CDN 风控/限流拦了请求——让用户去重新登录是死路
 *    （`decisions` R2 已定：403 归 `ErrorCode.SERVER`）；
 * 2. **这次请求必须真的带了 token**。匿名请求被站点要求登录（TDD §14 的 P4 风险）返回 401 时，
 *    如果也去清 token，就会把"站点要登录"误判成"我的登录挂了"；
 * 3. 其余状态码（5xx、429、404）一律不动登录态。
 */
internal object AuthFailure {

    fun decide(code: Int, requestHadToken: Boolean): AuthFailureAction = when {
        !requestHadToken -> AuthFailureAction.NONE
        code == 401 || code == 419 -> AuthFailureAction.EXPIRE
        else -> AuthFailureAction.NONE
    }
}
