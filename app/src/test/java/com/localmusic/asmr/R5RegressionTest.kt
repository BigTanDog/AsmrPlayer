package com.localmusic.asmr

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R5 五条反馈的回归守门（同 [R4RegressionTest] 的思路：工程没有 Compose UI 测试，只能守源码规则）。
 *
 * - #3 主题底色要暖、而且列表行与底色必须差得出来（否则卡片和背景糊成一片）；
 * - #4 下滑退出的阈值不能又拉回三位数（用户抱怨"要拖老大一截"）；
 * - #5 封面页必须是整张不吃裁的展示，不能又回到"固定边长的方块 + Crop"。
 * 真机证据见 docs/plans/2026-11-01-R5-暖色与封面自适应.md。
 */
class R5RegressionTest {

    private fun source(relative: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    /** 从 0xRRGGBB 抠出三通道 */
    private fun rgb(hex: Long): Triple<Int, Int, Int> =
        Triple(((hex shr 16) and 0xFF).toInt(), ((hex shr 8) and 0xFF).toInt(), (hex and 0xFF).toInt())

    /** WCAG 相对亮度：用来算底色和列表行的对比度，别凭眼睛说"差得出来" */
    private fun luminance(hex: Long): Double {
        val (r, g, b) = rgb(hex)
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(r) + 0.7152 * ch(g) + 0.0722 * ch(b)
    }

    /**
     * 把 `const val NAME = 72f` 里的数字抠出来（不走正则，直接按标记切片，免得转义绕晕）。
     *
     * R17 起下滑阈值/时长这类**动画调参**统一放在 `feature/player/PlayerExpandMath.kt`
     * 的 `const val ... = 72f` 里，不再是 PlayerScreen 的 `val ... = 72.dp`。
     */
    private fun floatConstant(text: String, name: String): Float {
        val marker = "val $name = "
        val at = text.indexOf(marker)
        if (at < 0) throw AssertionError("没找到 $name 的声明")
        val rest = text.substring(at + marker.length)
        val digits = rest.takeWhile { it.isDigit() }
        if (digits.isEmpty() || !rest.startsWith(digits + "f")) {
            throw AssertionError("$name 后面不是数字f：$rest")
        }
        return digits.toFloat()
    }

    /** 从 `background = Color(0xFF1B1512)` 里抠出 RGB */
    private fun colorOf(text: String, key: String): Long {
        val marker = "$key = Color(0xFF"
        val at = text.indexOf(marker)
        if (at < 0) throw AssertionError("主题里没找到 $key 的颜色")
        val hex = text.substring(at + marker.length).take(6)
        if (!Regex("[0-9A-Fa-f]{6}").matches(hex)) throw AssertionError("$key 的颜色不是 6 位十六进制：$hex")
        return hex.toLong(16)
    }

    @Test
    fun backgroundIsWarmNotColdBlack() {
        val text = source("ui/theme/Theme.kt")
        val bg = colorOf(text, "background")
        // 丢掉 R4 及以前的冷调近黑
        assertFalse("底色不能还是 #101114 那套冷黑", bg == 0x101114L)
        val (r, g, b) = rgb(bg)
        // 2026-11-02 用户重新设计配色（redesign-v4）：--l0 是 #121110，
        // 仍是"暖"的方向（R > G > B），但幅度比 R5 的 #1B1512 小得多——
        // 所以判据从"R 比 B 大至少 4"改成"三通道严格递减"，比的是方向而不是跨度。
        assertTrue("底色要偏暖：R > G > B（实际 R=$r G=$g B=$b）", r > g && g > b)
        assertTrue("别调到灰白，仍然是深色底", luminance(bg) < 0.05)
        // 行/卡片刻度：新设计里卡片与页面底只差一档（1.09），分层主要靠 --hair 描边，
        // 所以亮度比门槛从 1.15 降到 1.05，同时**另外**守住描边（见下一条断言）。
        val bgL = luminance(bg) + 0.05
        for (key in listOf("surfaceContainer", "surfaceContainerHigh", "surfaceContainerHighest")) {
            val l = luminance(colorOf(text, key)) + 0.05
            val ratio = if (l > bgL) l / bgL else bgL / l
            assertTrue("$key 与 background 的对比要 > 1.05（实际 $ratio）", ratio > 1.05)
        }
        // 卡片没有描边就会和页面底糊在一起（设计稿 .wc / .tcard 都带 1px hair）
        val card = source("ui/common/WorkCard.kt")
        assertTrue(
            "作品卡必须带 outline 描边：新配色下卡片与底只差 1.09 倍亮度，靠描边分层",
            card.contains("border(1.dp, MaterialTheme.colorScheme.outline"),
        )
    }

    @Test
    fun dismissThresholdStaysShort() {
        // R17：阈值随联动动画迁到 PlayerExpandMath（单一出处），规则不变：
        // 120dp 时代用户反馈"要下拉较大距离才能退出"，72dp 跟手又不误触
        val text = source("feature/player/PlayerExpandMath.kt")
        val dp = floatConstant(text, "DISMISS_THRESHOLD_DP")
        assertTrue("下滑收起阈值 $dp dp 太大，回到 120dp 那种手感了", dp <= 80f)
        assertTrue("也不能小到一划就走", dp >= 40f)
    }

    @Test
    fun coverPageShowsWholeArtwork() {
        val text = source("feature/player/PlayerPages.kt")
        val start = text.indexOf("internal fun CoverPage")
        assertTrue("没找到 CoverPage", start >= 0)
        val body = text.substring(start).substringBefore("\n@Composable")
        assertTrue("封面要整张完整显示（ContentScale.Fit），不能被裁", body.contains("ContentScale.Fit"))
        assertFalse("不能再按固定边长切方块", Regex("""val\s+side\s*=""").containsMatchIn(body))
        assertFalse("封面不能再用 Crop（横构图会被裁掉两侧）", body.contains("ContentScale.Crop"))
    }

    @Test
    fun detailHeaderKeepsOffscreenLayer() {
        // LG G7（Android 10）上详情页头部的文字整块不画（见 decisions/024、HANDOVER 坑 39），
        // 强制离屏图层是唯一验证过的解法；这条守住别在重构时被顺手删掉。
        // R19 把 Header 从 DetailScreen.kt 拆到了 DetailHeader.kt（控 20KB 单文件基线），
        // 断言本身不变，只是跟着代码换了文件。
        val text = source("feature/detail/DetailHeader.kt")
        // R24 起 Header 扩展了收藏爱心参数（showFavorite / favorited / onFavoriteClick），
        // 断言本身不变，只把匹配串从完整签名改为函数名前缀（否则会被默认参数卡住）。
        val start = text.indexOf("internal fun DetailHeader(")
        assertTrue("没找到 DetailHeader", start >= 0)
        // 注意：Header 自己就以 "private fun" 开头，不能拿它当截断标记（会切出空串让断言失效）
        val nextFun = text.indexOf("@Composable", start + 10)
        val body = if (nextFun > start) text.substring(start, nextFun) else text.substring(start)
        assertTrue("Header 函数体切不出来，守门失效", body.length > 200)
        assertTrue(
            "Header 的 Column 必须挂 graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)",
            body.contains("CompositingStrategy.Offscreen"),
        )
    }
}