package com.localmusic.asmr.feature.detail

import com.localmusic.asmr.data.remote.dto.PlaylistDto

/**
 * 播放列表收藏的纯规则（R24），抽出来是为了 JVM 单测能直接钉住。
 *
 * 口径（2026-12-18 用户确认）：
 * - 爱心实心 = 作品存在于**任意一个**播放列表；
 * - 点某一项 = 切换该列表的 `exist`，同时 `works_count` ±1；
 * - 已勾选再点 = 取消收藏（移除）；
 * - 写接口失败要回滚成点之前的样子。
 */
internal object FavoritePlaylistsRules {

    /** 爱心实心判据：任意播放列表 `exist == true` */
    fun anyFavorited(items: List<PlaylistDto>): Boolean = items.any { it.exist == true }

    /** 点这一项想切到的状态：未收藏 → 收藏，已收藏 → 取消 */
    fun nextExist(item: PlaylistDto): Boolean = item.exist != true

    /**
     * 把 [playlistId] 的 `exist` 设成 [exist]，`works_count` 跟着 ±1。
     *
     * **幂等**：已经等于目标值时原样返回。乐观更新与失败回滚共用这一条——
     * 回滚就是把 `exist` 再设回原来的值。找不到该 id 时原样返回。
     * 计数兜底不小于 0（服务端偶尔返回缺省 0 的 `works_count` 时不会减出负数）。
     */
    fun applyExist(items: List<PlaylistDto>, playlistId: String, exist: Boolean): List<PlaylistDto> {
        val index = items.indexOfFirst { it.id == playlistId }
        if (index < 0) return items
        val target = items[index]
        if ((target.exist == true) == exist) return items
        val delta = if (exist) 1 else -1
        return items.toMutableList().also {
            it[index] = target.copy(
                exist = exist,
                works_count = (target.works_count + delta).coerceAtLeast(0),
            )
        }
    }
}
