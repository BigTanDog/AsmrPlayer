package com.localmusic.asmr.data.local

/**
 * 目录树里的一个条目。
 *
 * [childCount] / [totalSizeBytes] 是可空字段：SAF 拿不到目录大小，必须递归求和，
 * 属于「异步补算」的值。为 null 表示还没算出来，界面显示 `—`，**不要当成 0**。
 */
data class LocalEntry(
    val docId: String,
    val name: String,
    val kind: MediaKind,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val childCount: Int? = null,
    val totalSizeBytes: Long? = null,
    val durationMs: Long? = null,
    /**
     * 行首封面的图片地址（R3 反馈 #4）。
     *
     * 三级回退（决定 019）：目录里的图 → 上一层作品的图 → 音频内嵌图。
     * 为 null 表示还没算出来或确实没有，界面显示字符占位。
     */
    val coverUri: String? = null,
)
