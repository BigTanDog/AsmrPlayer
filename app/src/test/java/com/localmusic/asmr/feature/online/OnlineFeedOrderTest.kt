package com.localmusic.asmr.feature.online

import com.google.gson.Gson
import com.localmusic.asmr.data.remote.dto.RecommenderRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 在线首页的「列表来源」与官方榜单接口（R21）。
 *
 * 两处容易被顺手改坏的地方：
 * 1. **chip 下标 ↔ 枚举顺序**：`FeedChipsRow` 用 0..4 传下标，`orderOf(index)` 靠
 *    `OnlineOrder.entries` 取。谁把枚举重排一下，界面上就会"点最热出评分"。
 * 2. **`recommenderUuid` 只在"为你推荐"里出现**：Gson 默认不序列化 null，
 *    热门榜的请求体里多带一个空串会被接口当非法值（实测空串 400）。
 */
class OnlineFeedOrderTest {

    @Test
    fun `chip 下标与枚举顺序绑定`() {
        assertEquals(OnlineOrder.LATEST, OnlineOrder.entries[0])
        assertEquals(OnlineOrder.HOT, OnlineOrder.entries[1])
        assertEquals(OnlineOrder.RATED, OnlineOrder.entries[2])
        assertEquals(OnlineOrder.POPULAR, OnlineOrder.entries[3])
        assertEquals(OnlineOrder.RECOMMEND, OnlineOrder.entries[4])
    }

    @Test
    fun `前三档用 order 参数，两个榜单不用`() {
        assertEquals("release", OnlineOrder.LATEST.order)
        assertEquals("dl_count", OnlineOrder.HOT.order)
        assertEquals("rate_average_2dp", OnlineOrder.RATED.order)
        // 这两个走 POST api/recommender 的两个接口，拼 order= 反而是错的口径
        assertEquals(null, OnlineOrder.POPULAR.order)
        assertEquals(null, OnlineOrder.RECOMMEND.order)
    }

    @Test
    fun `热门榜的请求体里不许出现 recommenderUuid`() {
        val json = Gson().toJson(RecommenderRequest(page = 1, subtitle = 0))
        assertFalse("热门榜不需要 uuid，带上会被判非法", json.contains("recommenderUuid"))
        assertTrue(json.contains("\"page\":1"))
        assertTrue(json.contains("\"subtitle\":0"))
    }

    @Test
    fun `为你推荐必须带 uuid`() {
        val json = Gson().toJson(
            RecommenderRequest(page = 2, subtitle = 1, recommenderUuid = "8a1b-uuid"),
        )
        assertTrue(json.contains("\"recommenderUuid\":\"8a1b-uuid\""))
        assertTrue(json.contains("\"page\":2"))
        assertTrue(json.contains("\"subtitle\":1"))
    }
}
