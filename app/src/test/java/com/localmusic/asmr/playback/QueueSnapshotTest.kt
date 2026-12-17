package com.localmusic.asmr.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 队列快照（R4 反馈 #5：退出 App 重开就没了）。
 *
 * 三个地方会出事，都在这里钉住：
 * - 该恢复的时候没恢复 → 重开 App 底部空空的；
 * - 不该恢复的时候恢复了 → 正在听的队列被上次那份换掉；
 * - 存进去再读出来丢字段 → 恢复出来的曲目没封面、不记进度、不能降级换线。
 */
class QueueSnapshotTest {

    private fun item(id: String, candidates: List<String> = emptyList()) = SnapshotItem(
        mediaId = id,
        uri = "https://cdn.example/$id.mp3",
        title = "曲目 $id",
        artist = "社团",
        artworkUri = "https://cdn.example/$id.jpg",
        progressKey = "progress-$id",
        relPath = "ASMR/$id.mp3",
        candidates = candidates,
    )

    @Test
    fun restoresOnlyWhenPlayerQueueIsEmpty() {
        val snapshot = QueueSnapshot(items = listOf(item("a")), index = 0, positionMs = 1_000L)

        // 服务刚起来 / 被系统杀掉后重启：队列空的，要恢复
        assertTrue(shouldRestore(existingCount = 0, snapshot = snapshot))
        // 还在播（服务活着）：不能覆盖
        assertFalse(shouldRestore(existingCount = 3, snapshot = snapshot))
        // 没有快照 / 快照是空的：什么都不做
        assertFalse(shouldRestore(existingCount = 0, snapshot = null))
        assertFalse(shouldRestore(existingCount = 0, snapshot = QueueSnapshot()))
    }

    @Test
    fun indexIsClampedIntoRestoredQueue() {
        // 上次播的是第 9 条，但用户中途删掉了后面的曲目
        assertEquals(2, restoreIndex(index = 9, size = 3))
        assertEquals(0, restoreIndex(index = -1, size = 3))
        assertEquals(1, restoreIndex(index = 1, size = 3))
        // 极端情况（队列为空）：不抛下标越界
        assertEquals(0, restoreIndex(index = 5, size = 0))
    }

    @Test
    fun jsonRoundTripKeepsEverythingNeededToRebuildMediaItem() {
        val original = QueueSnapshot(
            items = listOf(item("a"), item("b", candidates = listOf("https://cdn1/b.mp3", "https://cdn2/b.mp3"))),
            index = 1,
            positionMs = 754_000L,
        )

        // 用落盘那一对函数，而不是自己 Gson().fromJson(...)：
        // 走反射的写法在 release 包被 R8 去掉泛型签名后会退化成 LinkedTreeMap，
        // 单测跑不出来，只能在真机上 `ClassCastException`（见 snapshotToJson 的注释）
        val restored = snapshotFromJson(snapshotToJson(original))

        assertNotNull(restored)
        requireNotNull(restored)
        // 这一行就是 R4 装机即崩的那个雷：元素必须是 SnapshotItem 而不是 LinkedTreeMap
        assertTrue(restored.items[1] is SnapshotItem)
        assertEquals(original.index, restored.index)
        assertEquals(original.positionMs, restored.positionMs)
        assertEquals(2, restored.items.size)
        val second = restored.items[1]
        assertEquals("b", second.mediaId)
        assertEquals("https://cdn.example/b.mp3", second.uri)
        assertEquals("曲目 b", second.title)
        assertEquals("https://cdn.example/b.jpg", second.artworkUri)
        assertEquals("progress-b", second.progressKey)
        assertEquals("ASMR/b.mp3", second.relPath)
        // 候选链丢了就等于恢复出来的在线曲目不能降级换线
        assertEquals(listOf("https://cdn1/b.mp3", "https://cdn2/b.mp3"), second.candidates)
    }

    @Test
    fun brokenOrEmptyJsonBehavesLikeNoSnapshot() {
        // 老版本残留、用户手动改过、写入被截断：都当"没有快照"，绝不能抛
        assertEquals(null, snapshotFromJson(null))
        assertEquals(null, snapshotFromJson(""))
        assertEquals(null, snapshotFromJson("{oops"))
        assertEquals(0, snapshotFromJson("{}")?.items?.size)
    }
}
