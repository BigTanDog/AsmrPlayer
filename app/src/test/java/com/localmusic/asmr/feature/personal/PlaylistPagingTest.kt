package com.localmusic.asmr.feature.personal

import com.localmusic.asmr.data.remote.dto.PlaylistDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播放列表分页规则（R24 从 `PlaylistViewModel` 提出，收藏弹窗与播放列表页共用）。
 *
 * `Playlist.id` 是 String（TDD 避坑 35），跨页去重按 String 原值；翻页判据与原实现等价：
 * `totalCount` 缺失时靠"本页为空"收尾，不因为缺分页字段提前停或无限请求。
 */
class PlaylistPagingTest {

    private fun p(id: String?) = PlaylistDto(id = id, name = "n-$id")

    @Test
    fun mergePageSkipsMissingOrBlankIdsAndDedupesAcrossPages() {
        val seen = HashSet<String>()
        val first = PlaylistPaging.mergePage(
            seen,
            listOf(p("a"), p(null), p("  "), p("b"), p("a")),
        )
        assertEquals(listOf("a", "b"), first.map { it.id })

        val second = PlaylistPaging.mergePage(seen, listOf(p("b"), p("c")))
        assertEquals(listOf("c"), second.map { it.id })

        assertEquals(mutableSetOf("a", "b", "c"), seen)
    }

    @Test
    fun emptyPageAlwaysEnds() {
        assertFalse(PlaylistPaging.hasMore(page = 2, totalCount = 100, received = 0))
        assertFalse(PlaylistPaging.hasMore(page = 1, totalCount = 0, received = 0))
    }

    @Test
    fun totalCountDecides() {
        assertTrue(PlaylistPaging.hasMore(page = 1, totalCount = 21, received = 20))
        assertFalse(PlaylistPaging.hasMore(page = 2, totalCount = 20, received = 20))
        assertTrue(PlaylistPaging.hasMore(page = 1, totalCount = 25, received = 12, pageSize = 12))
        assertFalse(PlaylistPaging.hasMore(page = 3, totalCount = 25, received = 1, pageSize = 12))
    }

    @Test
    fun missingTotalKeepsPagingUntilAnEmptyPage() {
        assertTrue(
            "分页字段缺失（totalCount=0）时与原 PlaylistViewModel 一致：继续翻到空页",
            PlaylistPaging.hasMore(page = 1, totalCount = 0, received = 20),
        )
        assertTrue(PlaylistPaging.hasMore(page = 3, totalCount = 0, received = 3))
    }
}
