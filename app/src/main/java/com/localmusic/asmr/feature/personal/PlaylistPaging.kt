package com.localmusic.asmr.feature.personal

import com.localmusic.asmr.data.remote.AsmrApi
import com.localmusic.asmr.data.remote.dto.PlaylistDto

/**
 * 播放列表分页的去重与翻页判据（R24 从 `PlaylistViewModel` 提出来）。
 *
 * 现在有两个调用方：播放列表页（`get-playlists`）与详情页收藏弹窗
 * （`get-work-exist-status-in-my-playlists`）。两者主键都是 **String** 的 `Playlist.id`，
 * 翻页判据也相同，所以收在这一处，避免两份规则以后分叉。
 *
 * 没有复用 `WorkFeed`：那是按 `id: Long` 去重的工作流分页器（见 `PlaylistViewModel` 注释）。
 */
internal object PlaylistPaging {

    /**
     * 过滤没有 id / id 空白的项，并按出现顺序去重；返回本页真正新增的项。
     * `seen` 会被原地更新（跨页去重用）。
     */
    fun mergePage(seen: MutableSet<String>, received: List<PlaylistDto>): List<PlaylistDto> {
        val added = ArrayList<PlaylistDto>(received.size)
        received.forEach { playlist ->
            val id = playlist.id ?: return@forEach
            if (id.isNotBlank() && seen.add(id)) added += playlist
        }
        return added
    }

    /**
     * 还有没有下一页。[page] 是**已加载的页数**（从 1 开始）。
     *
     * - 本页一条都没返回 → 一定到底（服务端 `totalCount` 缺失时靠这条收尾）；
     * - `totalCount > 0` → 按总数判断；
     * - `totalCount <= 0`（分页字段缺失）→ 继续翻，直到某一页返回空。
     *   这与 `PlaylistViewModel` 原来的 `hasMore()` 口径一致。
     */
    fun hasMore(
        page: Int,
        totalCount: Int,
        received: Int,
        pageSize: Int = AsmrApi.PAGE_SIZE,
    ): Boolean = when {
        received <= 0 -> false
        totalCount > 0 -> page * pageSize < totalCount
        else -> true
    }
}
