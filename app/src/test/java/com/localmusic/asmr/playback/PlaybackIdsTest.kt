package com.localmusic.asmr.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 回归测试：详情页「当前播放」高亮的判据（R9）。
 *
 * 用户真机反馈：详情页点第 2 首 → 播放页点「下一首」（实际在播第 3 首）→ 下拉返回详情，
 * 高亮还停在第 2 首。根因不是布局，是详情页**存了一份「点播那一刻的 hash」**，
 * 播放器切歌后没人回写。
 *
 * 判据改成"只认播放器的 mediaId"之后，这里的重点就是那条不变式：
 * **mediaId 一变，高亮必须跟着变；mediaId 为空，一行都不许亮。**
 */
class PlaybackIdsTest {

    @Test
    fun `mediaId 契约是 asmr 前缀加 hash`() {
        // hash 自带斜杠（{workId}/{fileId}），按 decisions/009 第 2 条不做转义
        assertEquals("asmr:RJ01707990/3", PlaybackIds.remote("RJ01707990/3"))
    }

    @Test
    fun `下一首之后高亮要跟着播放器走`() {
        val hashes = listOf("W/1", "W/2", "W/3")
        fun highlighted(mediaId: String?) = hashes.filter { PlaybackIds.isCurrentRemote(mediaId, it) }

        // 点第 2 首起播：只有第 2 首亮
        assertEquals(listOf("W/2"), highlighted(PlaybackIds.remote("W/2")))
        // 播放页点「下一首」：播放器 mediaId 变了，详情页必须换到第 3 首（就是 R9 那个 bug）
        assertEquals(listOf("W/3"), highlighted(PlaybackIds.remote("W/3")))
        // 往回点：跟着回到第 2 首，不能两条同时亮
        assertEquals(listOf("W/2"), highlighted(PlaybackIds.remote("W/2")))
    }

    @Test
    fun `没有播放内容时一行都不亮`() {
        assertFalse(PlaybackIds.isCurrentRemote(null, "W/2"))
    }

    @Test
    fun `不可播的音轨永远不算当前项`() {
        // hash 为空的行走不进播放队列；不能因为"两边都是空"就把它点亮
        assertFalse(PlaybackIds.isCurrentRemote(null, null))
        assertFalse(PlaybackIds.isCurrentRemote("asmr:", null))
        assertFalse(PlaybackIds.isCurrentRemote("", "W/2"))
    }

    @Test
    fun `本地 mediaId 契约是 local 前缀加 docId`() {
        assertEquals(
            "local:content://media/external/audio/1",
            PlaybackIds.local("content://media/external/audio/1"),
        )
    }

    @Test
    fun `本地曲目的 mediaId 不会误命中在线行`() {
        assertFalse(PlaybackIds.isCurrentRemote(PlaybackIds.local("content://media/external/audio/1"), "W/2"))
    }

    // ---------------- R11：从 mediaId 反解 hash / workId ----------------

    @Test
    fun `mediaId 能反解出 hash`() {
        assertEquals("1699648/1", PlaybackIds.hashOf("asmr:1699648/1"))
        assertEquals(null, PlaybackIds.hashOf("local:content://media/external/audio/1"))
        assertEquals(null, PlaybackIds.hashOf("asmr:"))
        assertEquals(null, PlaybackIds.hashOf(null))
    }

    @Test
    fun `hash 第一段就是作品 id`() {
        // TDD §5.2 实测：hash = "{workId}/{fileId}"
        assertEquals(1699648L, PlaybackIds.workIdOf("1699648/1"))
        // 不是数字（自造的假 hash）→ 认不出，调用方按"没有字幕"处理
        assertEquals(null, PlaybackIds.workIdOf("W/2"))
        assertEquals(null, PlaybackIds.workIdOf(null))
    }

    // ---------------- R20：播放页点标题跳详情 ----------------

    @Test
    fun `mediaId 能直接反解出作品 id`() {
        assertEquals(241335L, PlaybackIds.workIdOfMedia("asmr:241335/467726"))
    }

    @Test
    fun `本地曲目与坏 id 都反解不出作品`() {
        // 本地音频没有作品详情页（用户 2026-11-21 口径：本地标题保持原样，不挂点击）
        assertEquals(null, PlaybackIds.workIdOfMedia("local:content://media/external/audio/1"))
        assertEquals(null, PlaybackIds.workIdOfMedia("asmr:"))
        assertEquals(null, PlaybackIds.workIdOfMedia("asmr:W/2"))
        assertEquals(null, PlaybackIds.workIdOfMedia(null))
    }
}
