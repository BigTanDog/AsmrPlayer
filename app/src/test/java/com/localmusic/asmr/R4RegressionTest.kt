package com.localmusic.asmr

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4 五条反馈的回归守门（同 [DetailImageModelTest]、[TouchGuardTest] 的思路）。
 *
 * 为什么读源码：工程只有 JVM 单测，没有 robolectric / compose ui-test，起不了渲染。
 * 这里守的是**规则**——把调用换回去用例立刻红：
 * - #1 详情页列表的修饰符链不能随迷你条出现而变化（否则整棵子树不重绘，头部空白）；
 * - #2 背景不能再用 Modifier.blur（API<31 上静默无效，用户看到的就是"没磨砂"）；
 * - #3 无字幕也要有第二页（空歌词占位），不能只给一页；
 * - #4 本地条目解析出的封面要按 docId 留住（重进目录时用，而不是丢弃重算）；
 * - #5 队列要落盘恢复，而且**恢复时不许 prepare**（一开 App 就出声是惊吓）。
 * 真机证据见 docs/plans/2026-11-01-R4。
 */
class R4RegressionTest {

    private fun source(relative: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    @Test
    fun detailListModifierDoesNotDependOnMiniPlayer() {
        val text = source("feature/detail/DetailScreen.kt")
        // 原缺陷：LazyColumn 修饰符里塞了 if (bottomBar == null) ... navigationBarsPadding()，
        // 迷你条一出现修饰符链就变，整棵子树绘制没重录 → 标题/meta/标签全没（R4 反馈 #1，也解释了 R2 的"头部空白"）
        assertFalse(
            "LazyColumn 的修饰符不能随 bottomBar 变化",
            Regex("""then\s*\(\s*if\s*\(\s*bottomBar""").containsMatchIn(text),
        )
        assertTrue(
            "迷你条的占位要写成两个分支里的 Composable，而不是拼进列表的修饰符",
            text.contains("if (bottomBar != null)"),
        )
    }

    @Test
    fun playerBackdropUsesCpuBlurInsteadOfRenderEffect() {
        val text = source("feature/player/PlayerBackdrop.kt")
        // Modifier.blur 要 API 31 的 RenderEffect，LG G7（Android 10）上什么都不做
        assertFalse(
            "背景不要再用 Modifier.blur：低版本静默无效，用户看到的是纯黑遮罩",
            // 只看 Modifier.blur(：BlurPixels.blur( 是我们自己的算子，正好满足这条规则
            Regex("""(?<!BlurPixels)\.blur\s*\(""").containsMatchIn(text),
        )
        assertTrue("磨砂要走纯 Kotlin 的 BlurPixels", text.contains("BlurPixels.blur("))
    }

    @Test
    fun lyricsPageExistsEvenWithoutLyrics() {
        val screen = source("feature/player/PlayerScreen.kt")
        val pages = source("feature/player/PlayerPages.kt")
        // 原缺陷：pageCount 按歌词是否为空算 → 没有字幕的曲目根本滑不到歌词页（R4 反馈 #3）
        assertFalse(
            "页数不能由歌词是否为空决定",
            Regex("""if\s*\(\s*lyrics\.isNotEmpty\(\)\s*\)""").containsMatchIn(screen),
        )
        assertTrue("页数固定两页", screen.contains("PLAYER_PAGE_COUNT"))
        assertTrue("空歌词要有占位", pages.contains("LyricsEmpty()"))
    }

    @Test
    fun localCoverSurvivesReload() {
        val text = source("feature/local/LocalViewModel.kt")
        // 原缺陷：封面解析结果只写回 state，一旦重新加载目录就被原始条目替换 → 封面又没了（R4 反馈 #4）
        assertTrue("解析出的条目要按 docId 留存", text.contains("resolvedMeta[it.docId] = it"))
        assertTrue("重新加载目录时优先用留存的条目", text.contains("resolvedMeta[it.docId] ?: it"))
        assertTrue("每次进目录都允许重算一次封面", text.contains("attemptedIds.clear()"))
    }

    @Test
    fun queueSnapshotRestoresWithoutStartingPlayback() {
        val text = source("playback/PlaybackConnection.kt")
        assertTrue("连上后要恢复上次的队列", text.contains("restoreFromSnapshot()"))
        assertTrue("事件里要落盘", text.contains("persistQueue(c, withItems = true)"))
        assertTrue("要有位置心跳", text.contains("SNAPSHOT_TICK_MS"))

        // 注意：恢复函数是 suspend（要等控制器把队列落地），匹配时别漏掉 suspend
        val restore = text.substringAfter("fun restoreFromSnapshot()")
            .substringBefore("private fun startSnapshotTicker()")
        assertTrue("要能切出恢复函数的函数体（切不出来说明函数名改了）", restore.contains("shouldRestore("))
        // 只装不播：一开 App 自动出声是惊吓，按下播放键时 ExoPlayer 自己会 prepare
        assertFalse("恢复队列时不能 prepare/play", Regex("""\.(prepare|play)\s*\(\s*\)""").containsMatchIn(restore))
        assertTrue("恢复前要判断队列是不是真的空的", restore.contains("shouldRestore("))
    }

    @Test
    fun queueSnapshotJsonDoesNotRelyOnGsonReflection() {
        val text = source("playback/QueueSnapshotStore.kt")
        // 原缺陷（R4 装机即崩）：QueueSnapshot::class.java 交给 Gson 反序列化后，
        // release 包里 List<SnapshotItem> 的泛型签名被 R8 删掉 → 元素变成 LinkedTreeMap，
        // 读 item.mediaId 时 ClassCastException。JVM 单测抓不到，只能守源码规则。
        // 只看代码行：注释里写着这个反例本身（解释为什么不能这么写），不能算违规
        val code = text.lineSequence()
            .filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }
            .joinToString("\n")
        assertFalse(
            "快照不许用 Gson 反射反序列化",
            Regex("""fromJson\s*\([^)]*::class\.java""").containsMatchIn(code),
        )
        assertTrue("要用手写的 snapshotToJson", text.contains("fun snapshotToJson("))
        assertTrue("要用手写的 snapshotFromJson", text.contains("fun snapshotFromJson("))
    }
}
