package com.localmusic.asmr.data.remote.dto

import androidx.annotation.Keep

/**
 * `/api/tracks/{id}` 返回的是**嵌套树**，层级不固定（见过「特典 / 格式 / 文件」三层）。
 *
 * `type` 的取值在 TDD §4.3 里标了 [未验证]，所以分类不能只信它——
 * 一律「type 优先，扩展名兜底」，见 `TrackTree.kindOf`。
 */
@Keep
data class TrackNodeDto(
    val type: String? = null,
    val title: String? = null,
    val hash: String? = null,
    val children: List<TrackNodeDto>? = null,
    val duration: Double = 0.0,
    val size: Long = 0L,
    val mediaStreamUrl: String? = null,
    val mediaDownloadUrl: String? = null,
    val streamLowQualityUrl: String? = null,
    val work: WorkRefDto? = null,
)

@Keep
data class WorkRefDto(
    val id: Long = 0L,
    val source_id: String? = null,
)
