package com.localmusic.asmr.data.remote.dto

import androidx.annotation.Keep

/**
 * 账号与个人内容（P3 / S8）的网络模型。
 *
 * 全部 `@Keep` + 字段可空：Gson 走 Unsafe 建对象，字段缺失就是 null；
 * 而 R8 会在 release 包里删掉/混淆字段名（坑 35：JVM 单测永远抓不到）。
 */

/** `POST /api/auth/me` 的 body。`recommenderUuid` 是源码里带的可选字段，我们不填 */
@Keep
data class LoginRequest(
    val name: String,
    val password: String,
    val recommenderUuid: String? = null,
)

@Keep
data class AuthUserDto(
    val loggedIn: Boolean? = null,
    val name: String? = null,
    val group: String? = null,
    val email: String? = null,
)

/**
 * ⚠️ **`token` 在顶层，不在 `user` 里**（TDD §6.9.2 强调过两次）。
 * 早期实现把它读成 `user.token`，表现为"登录接口 200 但永远拿不到 token"。
 */
@Keep
data class AuthResponseDto(
    val user: AuthUserDto? = null,
    val token: String? = null,
)

/**
 * 播放列表（网页上叫"标签"）。
 *
 * ⚠️ **`id` 是 String**：线上实测传 `"1"` 会被参数校验判 `Invalid value`，
 * 但它也不是数字（别做 `+1`、别当 Long 存）。
 */
@Keep
data class PlaylistDto(
    val id: String? = null,
    val name: String? = null,
    val user_name: String? = null,
    val works_count: Int = 0,
    val privacy: Int = 0,
    val description: String? = null,
    val mainCoverUrl: String? = null,
    val created_at: String? = null,
    val updated_at: String? = null,
    /**
     * 只有 `get-work-exist-status-in-my-playlists` 会带这个字段（R24）：
     * 当前作品是否在这个播放列表里。普通 `get-playlists` 返回里恒为 null。
     */
    val exist: Boolean? = null,
)

/**
 * `POST /api/playlist/add-works-to-playlist` 与 `remove-works-from-playlist` 的 body（R24）。
 *
 * 与网页前端 `app.c5f7e7ac.js` 的 `{id, works}` 逐字一致：**`id` 是 String**（见 [PlaylistDto.id]），
 * `works` 是作品数字 id 列表。两个写接口的响应体网站都未读取，只判 2xx。
 */
@Keep
data class PlaylistWorksRequest(
    val id: String,
    val works: List<Long>,
)

@Keep
data class PlaylistsResponseDto(
    val playlists: List<PlaylistDto>? = null,
    val pagination: PaginationDto? = null,
)

/**
 * `PUT /api/review` 的 body（TDD §4.1）。
 *
 * ⚠️ **`progress` 是状态字符串**（如「在听」），不是播放秒数（TDD §6.9.8）。
 * Gson 默认不序列化 null 字段，所以 `rating` / `review_text` 不填就不会出现在 body 里。
 */
@Keep
data class ReviewRequest(
    val work_id: Long,
    val rating: Double? = null,
    val review_text: String? = null,
    val progress: String? = null,
)
