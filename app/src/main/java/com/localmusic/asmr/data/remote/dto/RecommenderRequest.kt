package com.localmusic.asmr.data.remote.dto

import androidx.annotation.Keep
import com.localmusic.asmr.data.remote.AsmrApi

/**
 * `api/recommender` 那两个接口的请求体（R21）。
 *
 * 这三个字段是 asmr.one 前端实际发的（`POST` JSON，见 `decisions/047`）：
 * `keyword` / `page` / `pageSize` / `subtitle`，其中 `recommend-for-user` 多一个 `recommenderUuid`。
 *
 * `recommenderUuid` 为 null 时 Gson **不会**把它写进 JSON（默认不序列化 null），
 * 正好对应"热门榜单不需要它"；而 `recommend-for-user` 缺这个字段会被接口判 401/400。
 */
@Keep
data class RecommenderRequest(
    val keyword: String = "",
    val page: Int,
    val pageSize: Int = AsmrApi.PAGE_SIZE,
    /** 1 = 仅中文字幕（与 `/api/works` 同一个参数） */
    val subtitle: Int = 0,
    val recommenderUuid: String? = null,
)
