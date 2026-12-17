package com.localmusic.asmr.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 个人内容页的两条导航纪律（S8 计划 §3.6 / §5.3）。
 *
 * 1. **页面开关必须 `rememberSaveable`**：坑 22 的复发点，转屏回来不该退回在线页；
 * 2. **上下文条的 ✕ 只清标签、不关页面**：`showTagFeed` 与 `tagId` 合成一个状态的话，
 *    点 ✕ 整页会消失（这是审阅指出、实现前就差点踩进去的坑）。
 *
 * 为什么读源码而不是 UI 测试：本项目只有 JVM 单测（无 robolectric / compose ui-test），
 * 与 `TouchGuardTest` 同一套做法。
 */
class AccountNavTest {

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
    fun personalPagesSurviveRotation() {
        val text = source("ui/ShellScreen.kt")
        listOf("showCollection", "showPlaylists", "showTagFeed", "tagId", "tagName").forEach { name ->
            assertTrue(
                "ShellScreen 里的 $name 必须用 rememberSaveable，否则转屏退回在线页（坑 22）",
                Regex("""var $name by rememberSaveable""").containsMatchIn(text),
            )
        }
    }

    @Test
    fun feedListReadsLatestState() {
        val text = source("feature/feed/WorksFeedList.kt")
        assertTrue(
            "触底加载必须读 rememberUpdatedState 里的最新状态。" +
                "`LaunchedEffect(listState)` 的 key 不变就不会重启，闭包会一直持有首次组合那份" +
                "（那时 items 为空）→ total 恒为 0，翻页一次都不会触发，列表永远停在第一页。",
            text.contains("rememberUpdatedState(state)"),
        )
        assertTrue(
            "collect 里要读 latestState.items.size，不能读值参数 state",
            text.contains("latestState.items.size"),
        )
    }

    @Test
    fun overlayTopBarKeepsOffscreenLayer() {
        val text = source("ui/common/OverlayTopBar.kt")
        assertTrue(
            "顶栏必须带离屏图层：LG G7 上「返回箭头右边的文字」会被合成器整段跳过（只画出箭头，标题 0 像素）。" +
                "这与坑 39 是同一类问题，删掉这行四个二级页会一起变哑。",
            text.contains("CompositingStrategy.Offscreen"),
        )
    }

    @Test
    fun clearingTagDoesNotCloseThePage() {
        val text = source("ui/ShellScreen.kt")
        val block = Regex("""onClearTag = \{(.|\n)*?\}""").find(text)?.value
            ?: throw AssertionError("ShellScreen 里找不到 onClearTag 回调")
        assertFalse(
            "✕ 只清 tagId；把 showTagFeed 也置 false 会让页面直接消失（PRD FR-A8 要求就地回到普通作品流）",
            block.contains("showTagFeed = false"),
        )
        assertTrue("✕ 至少要清掉 tagId", block.contains("tagId = null"))
    }
}
