package com.localmusic.asmr.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 镜像选择是整个在线功能的地基：
 * 冷却记错镜像、`preferred` 指错线路，症状都是"偶尔请求打到某个坏域名上"。
 */
class MirrorRouterTest {

    private val mirrors = listOf(
        "https://a.example.com".toHttpUrl(),
        "https://b.example.com".toHttpUrl(),
        "https://c.example.com".toHttpUrl(),
    )

    private var now = 0L
    private fun router() = MirrorRouter(mirrors) { now }

    @Test
    fun orderCarriesOriginalIndex() {
        val entries = router().order()
        assertEquals(3, entries.size)
        entries.forEachIndexed { position, entry ->
            assertEquals("顺序不能变，但下标必须是原始下标", position, entry.index)
        }
    }

    @Test
    fun successPromotesPreferred() {
        val router = router()
        router.onSuccess(2)
        assertEquals(2, router.order().first().index)
    }

    @Test
    fun failurePutsMirrorIntoCooldown() {
        val router = router()
        router.onFailure(0)
        val indices = router.order().map { it.index }
        assertTrue("刚失败的镜像应该被排到后面", indices.indexOf(0) > 0)
    }

    @Test
    fun cooldownExpires() {
        val router = router()
        router.onFailure(0)
        now += 60_000                       // 退避最多 32 秒，一定已过期
        val indices = router.order().map { it.index }
        assertTrue("冷却过期后应该重新参与", indices.contains(0))
    }

    @Test
    fun manualOverrideAlwaysFirstAndNotCooling() {
        val router = router()
        val manual = "https://manual.example.com".toHttpUrl()
        router.override = manual

        val first = router.order().first()
        assertEquals(manual, first.url)
        assertEquals(-1, first.index)         // 不在内置列表里
        assertEquals(4, router.order().size)  // 手动的一个 + 内置的三个
    }

    @Test
    fun failureOfManualEntryDoesNotTouchState() {
        val router = router()
        router.override = "https://manual.example.com".toHttpUrl()
        router.onFailure(-1)                 // 手动填入的不参与冷却
        assertEquals(-1, router.order().first().index)
    }

    @Test
    fun outOfRangeIndexIsIgnored() {
        val router = router()
        router.onSuccess(99)
        router.onFailure(-5)
        assertEquals(3, router.order().size)
    }
}
