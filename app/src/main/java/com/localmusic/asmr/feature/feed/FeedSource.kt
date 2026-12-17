package com.localmusic.asmr.feature.feed

import com.localmusic.asmr.data.remote.ReviewFilter

/**
 * 一个作品流"从哪来"。分页、空态、错误态、卡片样式全都一样，只有取数接口不同。
 *
 * [stableKey] 同时是 ViewModel 的 key：**必须只由"数据源"决定**，
 * 不能掺进页码/刷新次数，否则每翻一页就换一个 ViewModel、列表会从第一页重来。
 */
sealed interface FeedSource {

    val stableKey: String

    /** 在线页的公开作品流（排序/中文字幕筛选由页面状态决定，不在 source 里） */
    data object Works : FeedSource {
        override val stableKey: String = "works"
    }

    /** 收藏（我的进度 / 我的评价） */
    data class Review(val filter: ReviewFilter) : FeedSource {
        override val stableKey: String = "review-${filter.storageValue}"
    }

    /** 某个播放列表（标签）下的作品 */
    data class Playlist(val id: String) : FeedSource {
        override val stableKey: String = "playlist-$id"
    }
}
