package com.localmusic.asmr.data.remote.interceptor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 两条最容易写错的判据（TDD §6.9.4 / §6.9.5），都抽成了纯函数，这里钉死：
 *
 * 1. `Authorization` **绝不发给 CDN**——越权 + 凭据泄漏最大的口子；
 * 2. **403 不清 token**——那是 CDN 风控拦了请求，引导用户去重新登录是条死路（R2 审阅 ②）。
 */
class AuthRulesTest {

    @Test
    fun attachesToApiHostOnly() {
        assertTrue(AuthHeaders.shouldAttach(com.localmusic.asmr.data.remote.Mirrors.PLACEHOLDER_HOST, null, "jwt"))
        assertTrue(AuthHeaders.shouldAttach("my.mirror.dev", "my.mirror.dev", "jwt"))
        assertFalse("R23 起不内置任何具体线路，旧镜像域不再自动带凭据", AuthHeaders.shouldAttach("api.asmr.one", null, "jwt"))
    }

    @Test
    fun neverAttachesToCdn() {
        assertFalse(
            "媒体域是第三方 CDN，token 递过去就是泄漏",
            AuthHeaders.shouldAttach("raw.kiko-play-niptan.one", null, "jwt"),
        )
        // 大小写不同也算 CDN
        assertFalse(AuthHeaders.shouldAttach("RAW.KIKO-PLAY-NIPTAN.one", null, "jwt"))
    }

    @Test
    fun skipsWhenNoToken() {
        val placeholder = com.localmusic.asmr.data.remote.Mirrors.PLACEHOLDER_HOST
        assertFalse(AuthHeaders.shouldAttach(placeholder, null, null))
        assertFalse(AuthHeaders.shouldAttach(placeholder, null, ""))
        assertFalse(AuthHeaders.shouldAttach(placeholder, null, "   "))
    }

    @Test
    fun unknownHostIsNotApiHost() {
        assertFalse(AuthHeaders.shouldAttach("example.com", null, "jwt"))
    }

    @Test
    fun expiresOn401And419() {
        assertEquals(AuthFailureAction.EXPIRE, AuthFailure.decide(401, requestHadToken = true))
        assertEquals(AuthFailureAction.EXPIRE, AuthFailure.decide(419, requestHadToken = true))
    }

    @Test
    fun doesNotExpireWhenRequestWasAnonymous() {
        assertEquals(
            "匿名请求被站点要求登录（TDD §14 的 P4 风险）不能算'我的登录失效'",
            AuthFailureAction.NONE,
            AuthFailure.decide(401, requestHadToken = false),
        )
    }

    @Test
    fun forbiddenIsNotAnAuthProblem() {
        assertEquals(
            "403 是 CDN 风控/限流，不是登录态问题；清 token 会让用户白白重登一次",
            AuthFailureAction.NONE,
            AuthFailure.decide(403, requestHadToken = true),
        )
    }

    @Test
    fun otherCodesKeepLoginState() {
        assertEquals(AuthFailureAction.NONE, AuthFailure.decide(200, requestHadToken = true))
        assertEquals(AuthFailureAction.NONE, AuthFailure.decide(404, requestHadToken = true))
        assertEquals(AuthFailureAction.NONE, AuthFailure.decide(429, requestHadToken = true))
        assertEquals(AuthFailureAction.NONE, AuthFailure.decide(500, requestHadToken = true))
    }
}
