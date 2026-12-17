package com.localmusic.asmr.data.auth

/**
 * 登录态（TDD 避坑 29：**只看 token 是否存在**，不另建 `isLoggedIn` 布尔）。
 *
 * [Unknown] 这一档是必须的：读 DataStore 是异步的，冷启动第一帧还不知道有没有 token。
 * 少了它，界面只能先按"未登录"渲染，读完再让 chips 突然跳出来（DSH 审阅第 6 条）。
 */
sealed interface AuthState {

    /** 还没读完本地凭据：既不算登录也不算未登录，**调用方按未登录渲染**，但别写提示 */
    data object Unknown : AuthState

    /** 没有 token */
    data object Anonymous : AuthState

    data class LoggedIn(val name: String?) : AuthState

    /** token 被清掉了（401/419 或密文解不开），但记得上次是谁，用来在设置页给一行提示 */
    data class Expired(val name: String?, val at: Long) : AuthState
}

/** 纯函数，便于单测：状态 → 是否展示个人内容入口 */
fun personalEntriesVisible(state: AuthState): Boolean = state is AuthState.LoggedIn

/**
 * 本地凭据 → 状态。三个入参就是 DataStore 里那三个键，没有别的真相来源。
 *
 * 顺序有意义：**有 token 就是登录态**，`expiredAt` 只在没有 token 时才拿来区分
 * 「从没登录过」和「登录过但失效了」。
 */
fun authStateOf(token: String?, name: String?, expiredAt: Long): AuthState = when {
    token != null -> AuthState.LoggedIn(name)
    expiredAt > 0L -> AuthState.Expired(name, expiredAt)
    else -> AuthState.Anonymous
}
