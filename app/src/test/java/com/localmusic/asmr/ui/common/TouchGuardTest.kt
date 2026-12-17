package com.localmusic.asmr.ui.common

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归守门（用户反馈 #3）：整屏叠层页面的根必须挂 [blockTouchesBelow]。
 *
 * 原缺陷：播放页里「封面与进度条之间的空档」「歌词页整片」都没有手势，点击顺着
 * 命中测试漏给底下那一层的列表行 —— 抽一下跳到别的作品、进度条瞬间归零。歌词页
 * 整片没有可点区域，所以是必现。
 *
 * 为什么用读源码而不是 Compose UI 测试：本项目只有 JVM 单测（`testImplementation`
 * 里没有 robolectric / ui-test-junit4，见 `app/build.gradle.kts`），起不了 Compose
 * 渲染。这里守的是「那条兜底还在根上」这一条规则——把 `blockTouchesBelow()` 删掉
 * 或用别的 Modifier 顶替，用例立刻红。真机行为证据见 `docs/plans/2026-11-01-S6`。
 */
class TouchGuardTest {

    private fun source(relative: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    private fun assertGuarded(relative: String) {
        val text = source(relative)
        assertTrue(
            "$relative 的根布局必须接 blockTouchesBelow()：叠在列表上的页面，空白区会漏点击",
            Regex("""fillMaxSize\(\)\s*\.blockTouchesBelow\(\)""").containsMatchIn(text),
        )
    }

    @Test
    fun playerOverlayBlocksTouches() {
        // R17：播放页叠层的根节点从 PlayerScreen 迁到 PlayerExpandHost（背景揭示、裁剪、手势都在宿主里），
        // 规则不变：叠在列表上的整屏节点，空白区的 down 必须被吃掉
        assertGuarded("feature/player/PlayerExpandHost.kt")
    }

    @Test
    fun detailOverlayBlocksTouches() {
        assertGuarded("feature/detail/DetailScreen.kt")
    }

    @Test
    fun settingsOverlayBlocksTouches() {
        assertGuarded("feature/settings/SettingsScreen.kt")
    }
}
