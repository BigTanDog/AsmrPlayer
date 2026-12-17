package com.localmusic.asmr.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 登录态的三个判据（S8 计划 §3.1）：
 *
 * 1. **有 token 就是登录态**，不另建布尔（TDD 避坑 29）；
 * 2. `expiredAt` 只在没有 token 时用来区分「从没登录」与「登录过但失效」；
 * 3. `Unknown`（还没读完 DataStore）**不算登录**，否则冷启动会先闪一下 chips。
 */
class AuthStateTest {

    @Test
    fun tokenWins() {
        assertEquals(AuthState.LoggedIn("祁"), authStateOf("jwt", "祁", 0L))
        assertEquals(
            "有 token 时旧的失效时间不该影响判断",
            AuthState.LoggedIn("祁"),
            authStateOf("jwt", "祁", 1_700_000_000_000L),
        )
    }

    @Test
    fun noTokenAndNoHistoryIsAnonymous() {
        assertEquals(AuthState.Anonymous, authStateOf(null, null, 0L))
    }

    @Test
    fun noTokenButHistoryIsExpired() {
        val expired = authStateOf(null, "祁", 1_700_000_000_000L)
        assertEquals(AuthState.Expired("祁", 1_700_000_000_000L), expired)
    }

    @Test
    fun entriesHiddenUnlessLoggedIn() {
        assertFalse("Unknown 是最容易写错的一档：读盘期间不能当成登录", personalEntriesVisible(AuthState.Unknown))
        assertFalse(personalEntriesVisible(AuthState.Anonymous))
        assertFalse(personalEntriesVisible(AuthState.Expired("祁", 1L)))
        assertTrue(personalEntriesVisible(AuthState.LoggedIn("祁")))
    }

    @Test
    fun loggedInStateKeepsNullName() {
        // 用户名可能没返回，界面要能容忍
        assertTrue(personalEntriesVisible(AuthState.LoggedIn(null)))
    }
}
