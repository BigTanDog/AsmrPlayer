package com.localmusic.asmr.feature.detail

import com.localmusic.asmr.data.remote.dto.WorkDto

/**
 * 把 `/api/work/{id}` 拿到的完整 [fresh] 合进列表页带过来的 [primary]。
 *
 * 存在的理由是 R2 反馈 #4：真机上出现过详情页头部**整片空白**（hero 有图、标题/社团/标签全没有），
 * 而 [WorkDto] 的每个字段都是可空、带默认值的（TDD §5.3：Gson 走 Unsafe，字段缺失就是 null），
 * 列表接口某次少给几个字段，头部就空了。本地反复点同一个作品又复现不出来，
 * 所以这里不去赌"列表 DTO 一定齐"：**先用已有字段立即渲染，再拉详情接口把缺的补上**。
 *
 * 与"整页等详情接口"的区别：那样 hero 会白一片；这里是异步合并，用户永远先看到已有的部分。
 * 规则只有一条：**primary 有值就用 primary**（它是用户点的那一条，封面/标题都和列表所见一致），
 * 空的才用 fresh 兜。
 */
internal fun mergeWork(primary: WorkDto, fresh: WorkDto): WorkDto = primary.copy(
    id = if (primary.id != 0L) primary.id else fresh.id,
    title = primary.title.orFallback(fresh.title),
    name = primary.name.orFallback(fresh.name),
    release = primary.release.orFallback(fresh.release),
    source_id = primary.source_id.orFallback(fresh.source_id),
    source_type = primary.source_type.orFallback(fresh.source_type),
    duration = if (primary.duration > 0) primary.duration else fresh.duration,
    rate_average_2dp = if (primary.rate_average_2dp > 0) primary.rate_average_2dp else fresh.rate_average_2dp,
    review_count = if (primary.review_count > 0) primary.review_count else fresh.review_count,
    dl_count = if (primary.dl_count != 0) primary.dl_count else fresh.dl_count,
    has_subtitle = primary.has_subtitle || fresh.has_subtitle,
    nsfw = primary.nsfw || fresh.nsfw,
    vas = primary.vas?.takeIf { it.isNotEmpty() } ?: fresh.vas,
    tags = primary.tags?.takeIf { it.isNotEmpty() } ?: fresh.tags,
    mainCoverUrl = primary.mainCoverUrl.orFallback(fresh.mainCoverUrl),
    samCoverUrl = primary.samCoverUrl.orFallback(fresh.samCoverUrl),
    thumbnailCoverUrl = primary.thumbnailCoverUrl.orFallback(fresh.thumbnailCoverUrl),
)

private fun String?.orFallback(fallback: String?): String? =
    if (isNullOrBlank()) fallback?.takeIf { it.isNotBlank() } else this
