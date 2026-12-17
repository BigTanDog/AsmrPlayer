package com.localmusic.asmr.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 时长缓存（S5 修复轮 #2 的回归测试）。
 *
 * 背景：自动切歌时 `player.duration` 已经是新曲的长度，
 * 旧曲的进度记录若读它，`duration - position >= 10s` 会算错。
 */
class DurationCacheTest {

    @Test
    fun remembersAndReadsBack() {
        val cache = DurationCache()
        cache.remember("asmr:abc", 1_234L)
        assertEquals(1_234L, cache.get("asmr:abc"))
    }

    @Test
    fun ignoresNonPositiveDurations() {
        val cache = DurationCache()
        cache.remember("asmr:abc", 0L)
        cache.remember("asmr:def", -1L)
        assertNull(cache.get("asmr:abc"))
        assertNull(cache.get("asmr:def"))
    }

    @Test
    fun evictsLeastRecentlyUsed() {
        val cache = DurationCache(maxEntries = 2)
        cache.remember("a", 100L)
        cache.remember("b", 200L)
        // 访问 a：a 变成"最近使用"，下次淘汰的应该是 b
        assertEquals(100L, cache.get("a"))
        cache.remember("c", 300L)
        assertNull(cache.get("b"))
        assertEquals(100L, cache.get("a"))
        assertEquals(300L, cache.get("c"))
    }
}
