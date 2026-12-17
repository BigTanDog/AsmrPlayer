package com.localmusic.asmr

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R8（v4 第三轮）的守门测试。
 *
 * 工程没有 Compose UI 测试（`AGENTS.md §5`），这三条 bug 又都是"布局结构"问题——
 * 真机上表现为"看着不齐 / 高低参差"，回到代码里就是几个常量与一句修饰符。
 * 所以按 [R5RegressionTest] 的办法：**守源码规则**，并写清楚为什么。
 *
 * - 队列：行高必须定值、行距必须由列表统一给、序号列必须在、当前项竖条不能占布局；
 * - 播放列表卡：标题固定占两行 + 卡片定高，否则行内两卡又会一高一矮；
 * - 详情页音轨：必须是"一块面板 + 分隔线"，不能再回到逐行独立小卡。
 */
class R8RegressionTest {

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
    fun queueRowsUseDraftMetrics() {
        val text = source("feature/player/QueueSheet.kt")

        // 设计稿 .qrow 是 height:48px —— 行高交给常量，别让内容撑
        assertTrue("队列行高必须是设计稿的 48dp", text.contains("val ROW_HEIGHT = 48.dp"))
        assertTrue("行必须用 height(ROW_HEIGHT) 定高", text.contains("height(ROW_HEIGHT)"))
        // 行距 6dp 由 LazyColumn 统一给；以前是每行 padding(vertical=3dp) 凑的，改行高就漂
        assertTrue("行距必须是 LazyColumn 的 spacedBy(ROW_GAP)", text.contains("spacedBy(ROW_GAP)"))
        assertTrue("行距取值要是设计稿 .qlist 的 6dp", text.contains("val ROW_GAP = 6.dp"))
        assertFalse(
            "行内不能再用 padding(vertical = …) 凑行距（会把首末行撑出多余空白）",
            text.contains("padding(vertical = 3.dp)"),
        )
        // 设计稿 .q 的两位序号：缺了它队列就没有"第几条"这个位置信号
        assertTrue("队列行要有两位序号", text.contains("padStart(2, '0')"))
        // 当前项竖条是叠层画的（.qrow.on::before），塞进 Row 里会把标题整体右移 → 六行对不齐
        assertTrue(
            "当前项竖条要叠层绘制（align(CenterStart) + padding），不能占正文内距",
            text.contains(".align(Alignment.CenterStart)")
        )
    }

    @Test
    fun playlistCardsKeepOneHeight() {
        val text = source("feature/personal/PlaylistScreen.kt")

        // 用户反馈：同一行两张卡一高一矮、作品数不在一条线上（真机量到 128 / 148 px）
        assertTrue("卡片要定高（heightIn(min = CARD_MIN_HEIGHT)）", text.contains("heightIn(min = CARD_MIN_HEIGHT)"))
        assertTrue("定高常量要在 112dp（两行标题 + 三行信息）", text.contains("val CARD_MIN_HEIGHT = 112.dp"))
        // 根因：标题 1 行 / 2 行时内容高度不同 → 用 minLines 把标题钉成两行
        assertTrue("标题必须固定占两行（minLines = 2），否则行内两卡又不等高", text.contains("minLines = 2"))
        assertTrue("标题行高要写死", text.contains("lineHeight = CARD_TITLE_LINE"))
        // 网格列数按草稿 auto-fill 语义给，窄屏 2 列、宽屏自动 3 列
        assertTrue("网格要用自适应列宽（草稿 minmax(150px,1fr)）", text.contains("GridCells.Adaptive"))
    }

    @Test
    fun detailTracksAreOnePanelWithHairlines() {
        val rows = source("feature/detail/DetailTrackRow.kt")
        // 设计稿 .row 行高 52px
        assertTrue("音轨行高要是设计稿的 52dp", rows.contains("val ROW_HEIGHT = 52.dp"))
        // 单容器 + 1px 分隔线（K6）：靠首末行圆角 + 左右竖线 + 非末行底线拼出来
        assertTrue("分隔线要自绘（drawBehind）", rows.contains("drawBehind"))
        assertTrue("非末行才画底线（末行去线）", rows.contains("if (!last)"))
        assertTrue("首行要给上圆角", rows.contains("if (first) PANEL_RADIUS"))

        val screen = source("feature/detail/DetailScreen.kt")
        assertTrue(
            "调用方要把首末行信息传下去，否则面板两端没有圆角",
            screen.contains("first = index == 0") && screen.contains("last = index == state.visible.lastIndex"),
        )
        // decisions/024：这块文字在 LG G7 上会被合成器跳过，离屏图层不能顺手删。
        // R19 起 Header 在 DetailHeader.kt（从 DetailScreen 拆出），断言不放宽
        assertTrue(
            "详情页 Header 必须保留离屏图层（decisions/024）",
            source("feature/detail/DetailHeader.kt").contains("CompositingStrategy.Offscreen"),
        )
    }
}
