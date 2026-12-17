package com.localmusic.asmr.feature.detail

import com.localmusic.asmr.data.remote.dto.TagDto
import com.localmusic.asmr.data.remote.dto.WorkDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归测试：详情页头部整片空白（R2 反馈 #4）。
 *
 * 列表接口的 DTO 字段可能缺失（全是可空字段，TDD §5.3），
 * 以前头部直接用列表 DTO 渲染，缺了就什么都没有；现在拉一次 /api/work/{id} 合并。
 * 规则：**primary 有值就不动，空的才用 fresh 兜**。
 */
class WorkMergeTest {

    @Test
    fun `列表 DTO 缺字段时用详情接口补上`() {
        val primary = WorkDto(id = 7, mainCoverUrl = "cover-list", samCoverUrl = "sam-list")
        val fresh = WorkDto(
            id = 7,
            title = "完整标题",
            name = "社团名",
            release = "2024-01-01",
            source_id = "RJ01234567",
            duration = 3600,
            tags = listOf(TagDto(1, "甜蜜")),
            rate_average_2dp = 4.5,
            review_count = 12,
        )

        val merged = mergeWork(primary, fresh)

        assertEquals("完整标题", merged.title)
        assertEquals("社团名", merged.name)
        assertEquals("RJ01234567", merged.source_id)
        assertEquals(3600L, merged.duration)
        assertEquals(4.5, merged.rate_average_2dp, 0.0)
        assertEquals(12, merged.review_count)
        assertEquals(listOf("甜蜜"), merged.tags?.map { it.name })
        // 列表那份封面是用户点的那一条所见，不能被详情接口换掉
        assertEquals("cover-list", merged.mainCoverUrl)
    }

    @Test
    fun `两边都有值时保留列表那份`() {
        val primary = WorkDto(id = 7, title = "列表标题", name = "列表社团")
        val fresh = WorkDto(id = 7, title = "详情标题", name = "详情社团")

        val merged = mergeWork(primary, fresh)

        assertEquals("列表标题", merged.title)
        assertEquals("列表社团", merged.name)
    }

    @Test
    fun `空串按缺失处理`() {
        val primary = WorkDto(id = 7, title = "", name = "   ")
        val fresh = WorkDto(id = 7, title = "详情标题", name = "详情社团")

        val merged = mergeWork(primary, fresh)

        assertEquals("详情标题", merged.title)
        assertEquals("详情社团", merged.name)
    }

    @Test
    fun `布尔与计数取并集`() {
        val primary = WorkDto(id = 7, has_subtitle = false, nsfw = true, review_count = 0)
        val fresh = WorkDto(id = 7, has_subtitle = true, nsfw = false, review_count = 3)

        val merged = mergeWork(primary, fresh)

        assertTrue(merged.has_subtitle)
        assertTrue(merged.nsfw)
        assertEquals(3, merged.review_count)
    }
}
