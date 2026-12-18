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

/**
 * `POST api/recommender/item-neighbors` 的请求体（R25，详情页「相似作品」）。
 *
 * 字段与 asmr.one 前端 `requestNeighbors()` 逐字一致（`decisions/051`）：
 * - `itemId` 是**作品数字 id**（传 `"RJ416809"` 会 400 `itemId: Invalid value`）；
 * - 两个数组必须固化为 `[]`（Gson 默认会把空列表写成 `[]`，不能置 null）；
 * - 网站只取首屏 20 条，App 同样只拉一页，不传 `page` / `pageSize`。
 */
@Keep
data class ItemNeighborsRequest(
    val keyword: String = "",
    val itemId: Long,
    val localSubtitledWorks: List<String> = emptyList(),
    val withPlaylistStatus: List<String> = emptyList(),
)
