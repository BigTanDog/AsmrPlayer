package com.localmusic.asmr.data.remote

import com.localmusic.asmr.data.remote.dto.AuthResponseDto
import com.localmusic.asmr.data.remote.dto.ItemNeighborsRequest
import com.localmusic.asmr.data.remote.dto.LoginRequest
import com.localmusic.asmr.data.remote.dto.PlaylistWorksRequest
import com.localmusic.asmr.data.remote.dto.PlaylistsResponseDto
import com.localmusic.asmr.data.remote.dto.RecommenderRequest
import com.localmusic.asmr.data.remote.dto.ReviewRequest
import com.localmusic.asmr.data.remote.dto.TrackNodeDto
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.data.remote.dto.WorksResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * 接口定义。匿名可用的部分只读；账号相关的部分（P3 / S8）多了一个登录与一个"标记/取消标记"。
 *
 * 路径来自 `Zyakusen/tsukiyo`（MIT）与 asmr.one 前端包 `app.c5f7e7ac.js` 的源码实证，见 TDD §4.1。
 * **域名不写在这里**：由 `MirrorFailoverInterceptor` 在运行时改写。
 *
 * R24 起补上播放列表收藏的三个接口（`get-work-exist-status-in-my-playlists` 与 add/remove）：
 * 只把作品加入 / 移出**已有**播放列表，不新建 / 编辑 / 删除播放列表（decisions/050）。
 */
interface AsmrApi {

    @GET("api/works")
    suspend fun works(
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int = PAGE_SIZE,
        // 这两个默认值不是随便取的：order 传 `updated_at` 会被接口判 400（实测）
        @Query("order") order: String = "release",
        @Query("sort") sort: String = "desc",
        @Query("subtitle") subtitle: Int = 0,
    ): WorksResponse

    /**
     * 官方「热门作品」榜单（R21）。**是 POST 带 JSON 体**，不是 `?order=` 的一种。
     *
     * 匿名可用，返回结构与 [works] 一致（`works` + `pagination`），
     * 但 `pagination.totalCount` 封顶 100（服务端只给前 100 条）。
     */
    @POST("api/recommender/popular")
    suspend fun popular(@Body body: RecommenderRequest): WorksResponse

    /**
     * 官方「为你推荐」（R21）。**必须带 `recommenderUuid`**：缺了 401、空串 400。
     *
     * 匿名 + 新 uuid 时返回的与 [popular] 同一批；已登录（带 Authorization）时会拿到另一批，
     * 见 `decisions/047` 的实测记录。
     */
    @POST("api/recommender/recommend-for-user")
    suspend fun recommendForUser(@Body body: RecommenderRequest): WorksResponse

    /**
     * 「相似作品」（R25）。详情页加载时调用，匿名可用；返回结构与 [works] 同构。
     *
     * 网站只在 `works` 非空时显示相似作品（一般 20 条）；`itemId` 必须是数字 id。
     */
    @POST("api/recommender/item-neighbors")
    suspend fun itemNeighbors(@Body body: ItemNeighborsRequest): WorksResponse

    /** 详情。字段是列表接口的超集，直接复用 [WorkDto]，多的字段 Gson 会忽略 */
    @GET("api/work/{id}")
    suspend fun work(@Path("id") id: Long): WorkDto

    /** 音轨树。嵌套结构，层级不固定，由 `TrackTree` 拍平 */
    @GET("api/tracks/{id}")
    suspend fun tracks(@Path("id") id: Long): List<TrackNodeDto>

    /** 关键词会被 Retrofit 做路径段 URL 编码 */
    @GET("api/search/{keyword}")
    suspend fun search(
        @Path("keyword", encoded = false) keyword: String,
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int = PAGE_SIZE,
        @Query("order") order: String = "dl_count",
        @Query("sort") sort: String = "desc",
        @Query("subtitle") subtitle: Int = 0,
    ): WorksResponse

    // ---------------- 账号（P3 / S8） ----------------
    //
    // 这一组都要求 `Authorization: Bearer <token>`（由 AuthInterceptor 统一挂），
    // 匿名调用会返回 `{"error":"No authorization token was found"}`。

    /** 登录。`token` 在响应**顶层**，不在 `user` 里（TDD §6.9.2） */
    @POST("api/auth/me")
    suspend fun login(@Body body: LoginRequest): AuthResponseDto

    /**
     * 收藏列表（返回结构与作品流同构）。
     *
     * `filter` 区分「我的进度 / 我的评价」——**具体取值是 S-1 待验证项**（TDD §17-7），
     * 统一收在 `ReviewFilter` 常量里，抓到之后只改一处。
     * 传 null 时不带该参数（= 全部收藏）。
     */
    @GET("api/review")
    suspend fun reviews(
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int = PAGE_SIZE,
        @Query("order") order: String = "updated_at",
        @Query("sort") sort: String = "desc",
        @Query("filter") filter: String? = null,
    ): WorksResponse

    /** 标记 / 评价。响应体形态未验证，故用 [Response] 拿到状态码而不是直接解析 */
    @PUT("api/review")
    suspend fun markReview(@Body body: ReviewRequest): Response<Unit>

    /** 取消标记 */
    @DELETE("api/review")
    suspend fun unmarkReview(@Query("work_id") workId: Long): Response<Unit>

    /** 播放列表（标签列表）。`filterBy=all` 是源码里的默认值 */
    @GET("api/playlist/get-playlists")
    suspend fun playlists(
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int = PAGE_SIZE,
        @Query("filterBy") filterBy: String = "all",
    ): PlaylistsResponseDto

    /** 某个标签下的作品。⚠️ `id` 是 String，传数字会被判 `Invalid value` */
    @GET("api/playlist/get-playlist-works")
    suspend fun playlistWorks(
        @Query("id") id: String,
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int = PAGE_SIZE,
    ): WorksResponse

    /**
     * 当前作品在各个播放列表里的存在状态（R24，详情页爱心弹窗的数据源）。
     *
     * 返回结构与 [playlists] 同构，每条多一个 `exist`；`version=2` 是网站同款参数。
     * `workID` 与加入时的 `works` 一样用作品数字 id。
     */
    @GET("api/playlist/get-work-exist-status-in-my-playlists")
    suspend fun workPlaylistStatus(
        @Query("workID") workId: Long,
        @Query("page") page: Int,
        @Query("pageSize") pageSize: Int = PAGE_SIZE,
        @Query("version") version: Int = 2,
    ): PlaylistsResponseDto

    /**
     * 把作品加入某个播放列表（R24）。网页端 `PlaylistDropdownItems` 点勾就调它。
     *
     * 响应体形态网站未使用，故用 [Response] 只看状态码；写接口不进 `Mirrors.shouldRetry` 白名单。
     */
    @POST("api/playlist/add-works-to-playlist")
    suspend fun addWorksToPlaylist(@Body body: PlaylistWorksRequest): Response<Unit>

    /** 把作品从某个播放列表移除（R24），body 与 [addWorksToPlaylist] 相同 */
    @POST("api/playlist/remove-works-from-playlist")
    suspend fun removeWorksFromPlaylist(@Body body: PlaylistWorksRequest): Response<Unit>

    companion object {
        const val PAGE_SIZE = 20
    }
}
