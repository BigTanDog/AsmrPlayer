package com.localmusic.asmr

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R15（2026-11-10 MVP 收尾审计）的接线守门。
 *
 * 这几条都是"某处有没有那句代码"的接线问题，没有纯函数可以测；与 R4/R11/S7 同一套做法。
 * 真机证据见 `docs/plans/2026-11-10-R15-MVP收尾审计.md`。
 */
class R15RegressionTest {

    private fun source(relative: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    /** 切到分钟数模式时必须摘掉「播完当前曲」的看守，否则曲末仍会停 */
    @Test
    fun sleepCountdownClearsAfterCurrentWatch() {
        val text = source("playback/PlaybackConnection.kt")
        val startCountdown = text.substringAfter("fun startSleepTimer").substringBefore("fun startSleepAfterCurrent")
        assertTrue(
            "startSleepTimer 必须先 stopSleepWatch()，两种模式互斥",
            startCountdown.contains("stopSleepWatch()"),
        )
        val startAfterCurrent = text.substringAfter("fun startSleepAfterCurrent").substringBefore("private fun finishSleepAfterCurrent")
        assertTrue(
            "startSleepAfterCurrent 必须取消倒计时，反向也一样",
            startAfterCurrent.contains("sleepTimer.cancel()"),
        )
    }

    /** 落盘的锁与 DataStore 写入必须整体在 IO 上，否则 onDestroy 的 runBlocking 有 ANR 风险 */
    @Test
    fun progressSaveSerializesOnIo() {
        val text = source("data/progress/ProgressStore.kt")
        assertTrue(
            "save 必须从 withContext(Dispatchers.IO) 开始，不能先在主线程拿锁",
            text.contains("suspend fun save(record: ProgressRecord) = withContext(Dispatchers.IO)"),
        )
        assertTrue("trim 在锁内复用，不再切调度器", text.contains("trimLocked()"))
    }

    /** 回前台指纹必须与列表展示用同一份过滤 */
    @Test
    fun foregroundSignatureUsesSameFilter() {
        assertTrue(
            "freshSignature 必须走 visibleSignature",
            source("data/local/LocalLibraryRepository.kt").contains("visibleSignature(t.children"),
        )
        assertTrue(
            "loadedSignature 必须走 visibleSignature",
            source("feature/local/LocalViewModel.kt").contains("loadedSignature = visibleSignature(entries)"),
        )
    }

    /** 刷新期间在途 loadMore 必须被取消，且空结果不能把 endReached 判死 */
    @Test
    fun refreshCancelsLoadMoreAndDoesNotUseEmptyPageAsEnd() {
        listOf(
            "feature/online/OnlineViewModel.kt",
            "feature/feed/WorksFeedViewModel.kt",
        ).forEach { file ->
            val text = source(file)
            assertTrue("$file：刷新要取消在途 loadMore", text.contains("loadMoreJob?.cancel()"))
            assertTrue("$file：刷新要保留旧列表", text.contains("items = if (keepItems) it.items else emptyList()"))
            assertTrue("$file：到底只看分页器", text.contains("endReached = !feed.hasMore"))
            assertFalse("$file：不能用 added.isEmpty() 判到底", text.contains("added.isEmpty()"))
            assertTrue("$file：取消要重抛", text.contains("catch (e: CancellationException)"))
        }
    }

    /** 字幕行起播后要直接打开歌词页（FR-D6a） */
    @Test
    fun subtitleRowOpensLyricsPage() {
        assertTrue(
            "DetailScreen 字幕行必须走 onPlayLyrics",
            source("feature/detail/DetailScreen.kt").contains("onPlayLyrics(audio)"),
        )
        val shell = source("ui/ShellScreen.kt")
        assertTrue(
            "ShellScreen 字幕起播要打开播放页并落在歌词页",
            shell.contains("onPlayLyrics = { track -> startPlayback(track, openPlayerPage = 1) }"),
        )
        // R17：初始页挂在 PlayerExpandState 上（ShellScreen 只装配），转屏也要保留
        assertTrue(
            "ShellScreen 要把初始页传给播放器",
            shell.contains("initialPage = playerExpand.startPage"),
        )
        assertTrue(
            "初始页要随转屏保留（Saver 存 showPlayer + startPage）",
            source("feature/player/PlayerExpandState.kt")
                .contains("listOf(it.showPlayer, it.startPage)"),
        )
        assertTrue(
            "PlayerScreen 的 pager 要接受初始页",
            source("feature/player/PlayerScreen.kt").contains("initialPage = initialPage.coerceIn"),
        )
    }

    /** zip 行不能点了没反应（FR-L9） */
    @Test
    fun archiveRowIsClickable() {
        val text = source("feature/local/LocalScreen.kt")
        assertTrue("zip 行要点得到", text.contains("entry.kind == MediaKind.ARCHIVE"))
        assertTrue("zip 点击要给提示", text.contains("MediaKind.ARCHIVE -> Toast.makeText"))
    }

    /** 刷新失败、列表非空时要有顶部错误条（PRD FR-O8） */
    @Test
    fun refreshFailureKeepsListWithBanner() {
        assertTrue(
            "在线页要有刷新失败条",
            source("feature/online/OnlineScreen.kt").contains("FeedErrorBanner("),
        )
        assertTrue(
            "收藏/标签流要有刷新失败条",
            source("feature/feed/WorksFeedList.kt").contains("FeedErrorBanner("),
        )
    }
}
