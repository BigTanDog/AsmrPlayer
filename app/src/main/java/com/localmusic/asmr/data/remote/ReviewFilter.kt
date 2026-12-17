package com.localmusic.asmr.data.remote

/**
 * 收藏列表的两类取值（PRD FR-A4，2026-11-01 由"页内两 tab"改为"设置页选项 + 单列表"）。
 *
 * **取值来源（S-1 已收口，2026-11-01 真机抓包）**：用户在 asmr.one 收藏页点了两个分组，
 * 网络面板里的两条请求是
 * ```
 * GET /api/review?order=updated_at&sort=desc&page=1                     ← 我的评价（不带 filter）
 * GET /api/review?order=updated_at&sort=desc&page=1&filter=marked        ← 我的进度
 * ```
 * 也就是说 `filter=marked` 才是「我的进度」；不带 filter 反而拿到的是「我的评价」那一份
 * （tsukiyo 源码里 filter 只是原样透传、从不赋值，所以拿不到这条证据，只能真机抓）。
 */
enum class ReviewFilter(val storageValue: String, val apiFilter: String?) {

    /** 我的进度：`filter=marked`（默认值，用户口径） */
    PROGRESS("progress", "marked"),

    /** 我的评价：**不带 filter**。传 null 时 Retrofit 会直接不拼这个参数 */
    REVIEWED("reviewed", null),
    ;

    companion object {
        val DEFAULT: ReviewFilter = PROGRESS

        /** DataStore 里存的是 [storageValue]；认不出来的值一律回落默认，不抛 */
        fun ofStorage(value: String?): ReviewFilter =
            entries.firstOrNull { it.storageValue == value } ?: DEFAULT

        val selectable: List<ReviewFilter> get() = entries.toList()
    }
}
