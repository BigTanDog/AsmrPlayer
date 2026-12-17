package com.localmusic.asmr.data.remote.dto

import androidx.annotation.Keep

/**
 * 作品列表响应。
 *
 * **分页字段在 `pagination` 子对象里，不在顶层**——读错的表现是"永远只有一页"或"无限加载"。
 */
@Keep
data class WorksResponse(
    val works: List<WorkDto>? = null,
    val pagination: PaginationDto? = null,
)

@Keep
data class PaginationDto(
    val currentPage: Int = 0,
    val pageSize: Int = 0,
    val totalCount: Int = 0,
)

/**
 * 作品卡片需要的字段。
 *
 * 所有字段都必须 `? = null` 并有默认值：Gson 走 Unsafe 直接写字段，
 * 标成非空的 `String` 在字段缺失时会是 `null`，第一次使用才 NPE（TDD §5.3）。
 */
@Keep
data class WorkDto(
    val id: Long = 0L,
    val title: String? = null,
    val name: String? = null,
    val nsfw: Boolean = false,
    val release: String? = null,
    val dl_count: Int = 0,
    val rate_average_2dp: Double = 0.0,
    val review_count: Int = 0,
    val duration: Long = 0L,
    val has_subtitle: Boolean = false,
    val source_id: String? = null,
    val source_type: String? = null,
    val vas: List<VaDto>? = null,
    val tags: List<TagDto>? = null,
    val mainCoverUrl: String? = null,
    val samCoverUrl: String? = null,
    val thumbnailCoverUrl: String? = null,

    /**
     * 「我的进度」的状态字符串（如「在听」）。
     *
     * ⚠️ **不是播放秒数**，也不是秒数的字符串形式（TDD §6.9.8）：名字太像，
     * 早期实现里有把它 `toLong()` 的写法，直接 `NumberFormatException`。
     * 只有 `/api/review` 返回的条目才带这个字段，作品流里恒为 null。
     */
    val progress: String? = null,
)

@Keep
data class TagDto(
    val id: Long = 0L,
    val name: String? = null,
)

@Keep
data class VaDto(
    val id: String? = null,
    val name: String? = null,
)
