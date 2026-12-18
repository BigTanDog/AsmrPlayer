package com.localmusic.asmr.feature.detail

import com.localmusic.asmr.data.remote.dto.PlaylistDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 收藏开关的纯规则（R24，decisions/050）。
 *
 * 钉住三条用户口径与一条失败兜底：
 * 1. 爱心实心 = 作品存在于**任意一个**播放列表；
 * 2. 点某一项 = 切换该列表 `exist`，同时 `works_count` ±1；
 * 3. 已勾选再点 = 取消（从该列表移除）；
 * 4. 写接口失败回滚 = 把 `exist` 再设回原值，计数恢复且不漂移。
 */
class FavoritePlaylistsRulesTest {

    private fun playlist(
        id: String?,
        exist: Boolean? = null,
        count: Int = 0,
        name: String? = id,
    ) = PlaylistDto(id = id, name = name, works_count = count, exist = exist)

    @Test
    fun anyFavoritedOnlyWhenSomePlaylistContainsTheWork() {
        assertFalse(FavoritePlaylistsRules.anyFavorited(emptyList()))
        assertFalse(
            FavoritePlaylistsRules.anyFavorited(
                listOf(playlist("a", exist = false), playlist("b", exist = null))
            )
        )
        assertTrue(
            FavoritePlaylistsRules.anyFavorited(
                listOf(playlist("a", exist = false), playlist("b", exist = true))
            )
        )
    }

    @Test
    fun nextExistToggles() {
        assertTrue("未收藏(null) 点一下是加入", FavoritePlaylistsRules.nextExist(playlist("a", exist = null)))
        assertTrue("未收藏(false) 点一下是加入", FavoritePlaylistsRules.nextExist(playlist("a", exist = false)))
        assertFalse("已收藏(true) 点一下是取消", FavoritePlaylistsRules.nextExist(playlist("a", exist = true)))
    }

    @Test
    fun applyExistAddIncrementsCountAndOnlyTouchesTarget() {
        val items = listOf(playlist("a", exist = false, count = 7), playlist("b", exist = false, count = 3))
        val updated = FavoritePlaylistsRules.applyExist(items, "b", true)
        assertEquals(false, updated[0].exist)
        assertEquals(7, updated[0].works_count)
        assertEquals(true, updated[1].exist)
        assertEquals(4, updated[1].works_count)
    }

    @Test
    fun applyExistRemoveDecrementsCount() {
        val items = listOf(playlist("liked", exist = true, count = 599, name = "__SYS_PLAYLIST_LIKED"))
        val updated = FavoritePlaylistsRules.applyExist(items, "liked", false)
        assertEquals(false, updated[0].exist)
        assertEquals(598, updated[0].works_count)
        assertEquals("__SYS_PLAYLIST_LIKED", updated[0].name)
    }

    @Test
    fun applyExistIsIdempotentSoFailedRequestCanRollBackExactly() {
        val original = playlist("a", exist = false, count = 10)
        val items = listOf(original)

        // 乐观加入
        val added = FavoritePlaylistsRules.applyExist(items, "a", true)
        assertEquals(true, added[0].exist)
        assertEquals(11, added[0].works_count)

        // 已经等于目标值：不重复加/减
        assertSame(added, FavoritePlaylistsRules.applyExist(added, "a", true))

        // 失败回滚：再设回原值，计数精确复原
        val rolledBack = FavoritePlaylistsRules.applyExist(added, "a", false)
        assertEquals(false, rolledBack[0].exist)
        assertEquals(10, rolledBack[0].works_count)

        // 取消方向同理
        val removed = FavoritePlaylistsRules.applyExist(items, "a", false)
        assertSame("本来就是未收藏，取消是 no-op", items, removed)
    }

    @Test
    fun removeNeverDrivesCountNegative() {
        val items = listOf(playlist("a", exist = true, count = 0))
        val updated = FavoritePlaylistsRules.applyExist(items, "a", false)
        assertEquals(false, updated[0].exist)
        assertEquals(0, updated[0].works_count)
    }

    @Test
    fun unknownIdIsNoOp() {
        val items = listOf(playlist("a", exist = true, count = 2))
        assertSame(items, FavoritePlaylistsRules.applyExist(items, "missing", false))
        assertSame(items, FavoritePlaylistsRules.applyExist(items, "missing", true))
    }
}
