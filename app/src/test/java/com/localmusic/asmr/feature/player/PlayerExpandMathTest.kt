package com.localmusic.asmr.feature.player

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 联动动画纯函数的正反例（`AGENTS.md §5`：关键路径必须有正反例覆盖）。
 *
 * 这些分支每一条都对应过测试 app 或真机上的一次现场，不是凑覆盖率：
 * 行程符号、半透明、双封面、圆角变直角、贴边露馅、歌词页起播。
 */
class PlayerExpandMathTest {
    private val mini = Rect(14f, 900f, 54f, 940f)
    private val full = Rect(100f, 200f, 900f, 1000f)

    @Test
    fun lerpRect_atEndpoints() {
        assertEquals(mini, PlayerExpandMath.lerpRect(mini, full, 0f))
        assertEquals(full, PlayerExpandMath.lerpRect(mini, full, 1f))
    }

    @Test
    fun lerpRect_midpoint() {
        val mid = PlayerExpandMath.lerpRect(mini, full, 0.5f)
        assertEquals((mini.left + full.left) / 2, mid.left, 0.01f)
        assertEquals((mini.top + full.top) / 2, mid.top, 0.01f)
        assertEquals((mini.right + full.right) / 2, mid.right, 0.01f)
        assertEquals((mini.bottom + full.bottom) / 2, mid.bottom, 0.01f)
    }

    @Test
    fun lerpRect_clampsOutOfRangeFraction() {
        assertEquals(mini, PlayerExpandMath.lerpRect(mini, full, -0.5f))
        assertEquals(full, PlayerExpandMath.lerpRect(mini, full, 1.5f))
    }

    @Test
    fun alphas_rampAndClamp() {
        assertEquals(0f, PlayerExpandMath.backdropAlpha(0f), 0.001f)
        assertEquals(1f, PlayerExpandMath.backdropAlpha(0.15f), 0.001f)
        assertEquals(1f, PlayerExpandMath.backdropAlpha(1f), 0.001f)
        assertEquals(0f, PlayerExpandMath.backdropAlpha(-1f), 0.001f)
        assertEquals(1f, PlayerExpandMath.miniAlpha(0f), 0.001f)
        assertEquals(0f, PlayerExpandMath.miniAlpha(0.25f), 0.001f)
        assertEquals(0f, PlayerExpandMath.contentAlpha(0.1f), 0.001f)
        assertEquals(1f, PlayerExpandMath.contentAlpha(0.3f), 0.001f)
        assertEquals(0f, PlayerExpandMath.contentAlpha(-1f), 0.001f)
    }

    @Test
    fun midCollapse_staysOpaque() {
        // 回归（用户第二轮反馈 #2）：收起走到一半不许半透明，否则"播放页像贴上去的"
        assertEquals(1f, PlayerExpandMath.backdropAlpha(0.5f), 0.001f)
        assertEquals(1f, PlayerExpandMath.contentAlpha(0.5f), 0.001f)
        assertEquals(1f, PlayerExpandMath.backdropAlpha(0.3f), 0.001f)
        assertEquals(1f, PlayerExpandMath.contentAlpha(0.3f), 0.001f)
    }

    @Test
    fun collapse_keepsBackdropColorUntilBar() {
        // 回归（用户第四轮反馈 #1）：收起中后段不再"渐变回条底色"，
        // 背景全程保持原色 + 不透明，只在贴近迷你条的那一小段交还。
        assertEquals(1f, PlayerExpandMath.backdropAlpha(0.5f), 0.001f)
        assertEquals(1f, PlayerExpandMath.backdropAlpha(0.3f), 0.001f)
        assertEquals(1f, PlayerExpandMath.backdropAlpha(0.15f), 0.001f)
        assertEquals(0f, PlayerExpandMath.backdropAlpha(0f), 0.001f)
    }

    @Test
    fun handoff_miniCoverHiddenUntilLanded() {
        // 回归（用户第三轮反馈 #3 + 截图）：飞行封面落地前迷你条封面全程隐藏，
        // 任何时刻不透视、不叠两张封面
        assertEquals(1f, PlayerExpandMath.miniCoverAlpha(0f), 0.001f)
        assertEquals(0f, PlayerExpandMath.miniCoverAlpha(0.001f), 0.001f)
        assertEquals(0f, PlayerExpandMath.miniCoverAlpha(0.5f), 0.001f)
        assertEquals(1f, PlayerExpandMath.miniAlpha(0f), 0.001f)
        assertEquals(0f, PlayerExpandMath.miniAlpha(0.08f), 0.001f)
    }

    @Test
    fun controls_riseFromScreenBottom() {
        // 回归（用户第三轮反馈 #1）：控件与面板同步，从屏幕底缘外升进 / 收回，不过冲
        assertEquals(240f, PlayerExpandMath.controlsRiseDp(0f), 0.01f)
        assertEquals(0f, PlayerExpandMath.controlsRiseDp(1f), 0.01f)
        assertEquals(120f, PlayerExpandMath.controlsRiseDp(0.5f), 0.01f)
        assertTrue(PlayerExpandMath.controlsRiseDp(0.6f) > 0f)
        // 不允许过冲（负值会把控件顶到目标位上方）
        assertEquals(0f, PlayerExpandMath.controlsRiseDp(1.4f), 0.01f)
    }

    @Test
    fun sheetCorner_growsThenHoldsToTop() {
        // 回归（用户第四轮反馈 #2）：圆角长满后保持到顶端，不再回到直角
        assertEquals(0f, PlayerExpandMath.sheetTopCornerDp(0f), 0.001f)
        assertEquals(24f, PlayerExpandMath.sheetTopCornerDp(0.25f), 0.001f)
        assertEquals(24f, PlayerExpandMath.sheetTopCornerDp(0.5f), 0.001f)
        assertEquals(24f, PlayerExpandMath.sheetTopCornerDp(1f), 0.001f)
        assertEquals(12f, PlayerExpandMath.sheetTopCornerDp(0.125f), 0.01f)
    }

    @Test
    fun sheetCorner_fillGapOnlyWhenFlush() {
        // 回归（用户第四轮反馈 #2）：贴到屏幕顶端时缺口要补底，中途仍让圆角对列表可见
        assertEquals(0f, PlayerExpandMath.topCornerFillAlpha(0f), 0.001f)
        assertEquals(0f, PlayerExpandMath.topCornerFillAlpha(0.9f), 0.001f)
        assertEquals(0f, PlayerExpandMath.topCornerFillAlpha(PlayerExpandMath.CORNER_FILL_FROM), 0.001f)
        assertEquals(0.5f, PlayerExpandMath.topCornerFillAlpha(0.98f), 0.001f)
        assertEquals(1f, PlayerExpandMath.topCornerFillAlpha(1f), 0.001f)
    }

    @Test
    fun coverCorner_isSharedByAllThreeCovers() {
        // 回归（用户 2026-11-13）：迷你条封面、播放页封面、飞行封面共用 6dp 圆角，
        // 不允许再出现 10dp↔6dp 两套值（小封面四个角的弧度要和播放页封面一致）
        assertEquals(6f, PlayerExpandMath.COVER_CORNER_DP, 0.001f)
    }

    @Test
    fun coverHandoff_flipsExactlyAtFullExpansion() {
        // 过渡期间飞行封面在场、封面页那张隐藏；落定后互换。
        // 两者在 f=1 是同一矩形同一张图，互换不可见；而封面页那张必须回场，否则左右滑翻页不跟手。
        assertEquals(1f, PlayerExpandMath.flyingCoverAlpha(0f), 0.001f)
        assertEquals(1f, PlayerExpandMath.flyingCoverAlpha(0.999f), 0.001f)
        assertEquals(0f, PlayerExpandMath.flyingCoverAlpha(1f), 0.001f)
        assertEquals(0f, PlayerExpandMath.coverPageAlpha(0.999f), 0.001f)
        assertEquals(1f, PlayerExpandMath.coverPageAlpha(1f), 0.001f)
        // 任何时刻恰有一个在场，不会双双消失闪一帧
        for (f in listOf(0f, 0.3f, 0.9f, 0.999f, 1f)) {
            assertEquals(
                1f,
                PlayerExpandMath.flyingCoverAlpha(f) + PlayerExpandMath.coverPageAlpha(f),
                0.001f,
            )
        }
    }

    @Test
    fun coverRectOnScreen_detectsLyricsPageStart() {
        // 从歌词页起播（FR-D6a）：page 0 被摆在屏幕左侧外 → 不放飞行封面
        assertFalse(PlayerExpandMath.coverRectOnScreen(Rect(-1080f, 200f, 0f, 1200f), 1080f))
        assertTrue(PlayerExpandMath.coverRectOnScreen(Rect(0f, 200f, 1080f, 1200f), 1080f))
        assertTrue(PlayerExpandMath.coverRectOnScreen(Rect(40f, 200f, 1040f, 1200f), 1080f))
        assertFalse(PlayerExpandMath.coverRectOnScreen(Rect(1080f, 200f, 2160f, 1200f), 1080f))
    }

    @Test
    fun coverRectOnScreen_missingAnchorIsNotVisible() {
        // 还没量出来（或没有封面）时不放飞行封面
        assertFalse(PlayerExpandMath.coverRectOnScreen(null, 1080f))
    }

    @Test
    fun decideRelease_fastFlingDown_collapses() {
        assertEquals(
            PlayerExpandMath.Release.COLLAPSE,
            PlayerExpandMath.decideRelease(0.97f, 1500f, 1000f, 216f),
        )
    }

    @Test
    fun decideRelease_smallSlowDrag_expands() {
        assertEquals(
            PlayerExpandMath.Release.EXPAND,
            PlayerExpandMath.decideRelease(0.9f, 100f, 1000f, 216f),
        )
    }

    @Test
    fun decideRelease_pastThreshold_collapses() {
        assertEquals(
            PlayerExpandMath.Release.COLLAPSE,
            PlayerExpandMath.decideRelease(0.7f, 50f, 1000f, 216f),
        )
    }

    @Test
    fun decideRelease_upwardVelocity_expands() {
        assertEquals(
            PlayerExpandMath.Release.EXPAND,
            PlayerExpandMath.decideRelease(0.9f, -2000f, 1000f, 216f),
        )
    }

    @Test
    fun decideRelease_extremeTravel_doesNotCrash() {
        // 锚点还没量出来时 travel 被调用方兜底成 1px：极端值不崩、判定仍合理
        assertEquals(
            PlayerExpandMath.Release.COLLAPSE,
            PlayerExpandMath.decideRelease(0f, 0f, 1f, 0.5f),
        )
    }

    @Test
    fun coverTravel_isPositiveDownwardDistance() {
        // 回归（测试 app 首版实测抓出）：曾写成 full.top - mini.top 得负数，
        // 被兜底成 1px，第一帧拖动就把 progress 打到 0 → 整页瞬间塌掉、松手反而弹回
        assertEquals(1313f, PlayerExpandMath.coverTravelPx(1815f, 502f), 0.01f)
    }

    @Test
    fun coverTravel_invertedOrMissing_fallsBackToOne() {
        assertEquals(1f, PlayerExpandMath.coverTravelPx(502f, 1815f), 0.01f)
        assertEquals(1f, PlayerExpandMath.coverTravelPx(0f, 0f), 0.01f)
    }
}
