package com.localmusic.asmr.feature.player

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.geometry.Rect

/**
 * 播放条 ↔ 播放页联动动画的**纯函数唯一出处**。
 *
 * 一个 `progress`（0 = 迷你条，1 = 全屏）驱动整段过渡：揭示裁剪矩形、背景/内容透明度、
 * 控件升降、顶部圆角与缺口补底、飞行封面与封面页的交接、松手判定。
 * 全部是无状态纯函数，JVM 单测直接覆盖正反例（`PlayerExpandMathTest`）。
 *
 * 数值来自 `animtest/` 测试 app 上用户逐轮拍板的观感（2026-11-12/13，四轮反馈），
 * 改观感只改这一处；动机见 `docs/decisions/043`、`docs/plans/2026-11-12-播放条与播放页联动动画.md`。
 *
 * 口径回顾：
 * - 收起后半程**不许半透明**：背景 f≥0.15、内容 f≥0.3 恒不透明；
 * - 背景**不向迷你条底色渐变**（第四轮反馈 #1），只在起终点 15% 内淡入淡出；
 * - 顶部圆角长满后**保持到顶端**（第四轮反馈 #2），贴边时圆角缺口用同一份背景补齐；
 * - 底部控件从屏幕底缘外升进来 / 收回去，与面板同步（第三轮反馈 #1）；
 * - 飞行封面落地前全程不透明；收起慢尾更长（第三轮 #2），整段再放慢（第四轮 #3）。
 */
object PlayerExpandMath {
    /** 下滑收起的位移阈值（dp）；调用方换算成 px 传入（TDD §11.8，R5 反馈 #4 定 72dp） */
    const val DISMISS_THRESHOLD_DP = 72f

    /** 快滑收起的速度阈值（px/s，向下为正） */
    const val FLING_VELOCITY_PX = 800f

    /** 点击→升满 450ms（动画本体；另有 1 帧左右分发延迟） */
    const val EXPAND_ANIM_MS = 450

    /** 满屏→收回 550ms（比展开长，配 COLLAPSE_EASING 的慢尾） */
    const val COLLAPSE_ANIM_MS = 550

    /** 标题块渐入时轻微上移的最大距离（dp） */
    const val CONTENT_RISE_DP = 16f

    /** 底部控件行程（dp）：从屏幕底缘外升进位置 / 收回屏幕底缘外 */
    const val CONTROLS_RISE_DP = 240f

    /** 面板顶部圆角（dp）：前 25% 行程长满，之后保持到顶端 */
    const val SHEET_CORNER_DP = 24f

    /** 圆角长满所用的进度窗口 */
    const val SHEET_CORNER_RAMP = 0.25f

    /** 面板顶进入这个进度后，把圆角缺口用同一份背景补上（贴边不露馅） */
    const val CORNER_FILL_FROM = 0.96f

    /** 封面圆角（dp）：迷你条封面、播放页封面、飞行封面**共用同一个值**
     *  （用户 2026-11-13：小封面「四个角的弧度要与播放页里的封面一致」，所以不再做 10↔6 的插值） */
    const val COVER_CORNER_DP = 6f

    /** 展开/弹回（ease-out expo 味）：贴近状态栏时自然衰减 */
    val SETTLE_EASING: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** 收起专用：更长的慢尾，封面贴近最小尺寸的最后一段明显衰减 */
    val COLLAPSE_EASING: Easing = CubicBezierEasing(0.12f, 0.84f, 0.24f, 1f)

    private fun lerp(a: Float, b: Float, f: Float): Float = a + (b - a) * f

    private fun ramp(x: Float, from: Float, to: Float): Float = ((x - from) / (to - from)).coerceIn(0f, 1f)

    /** 揭示矩形：迷你条矩形 → 全屏矩形，逐分量插值 */
    fun lerpRect(start: Rect, end: Rect, fraction: Float): Rect {
        val f = fraction.coerceIn(0f, 1f)
        return Rect(
            left = lerp(start.left, end.left, f),
            top = lerp(start.top, end.top, f),
            right = lerp(start.right, end.right, f),
            bottom = lerp(start.bottom, end.bottom, f),
        )
    }

    /**
     * 背景层：前 15% 行程淡入（收起时同一段淡出，把迷你条原样交还），f≥0.15 恒不透明。
     * 不再向条底色渐变——中后段整片变色很违和（第四轮反馈 #1）。
     */
    fun backdropAlpha(fraction: Float): Float = ramp(fraction, 0f, 0.15f)

    /** 播放页内容：f≥0.3 恒不透明；只在贴近迷你条的那一小段让位 */
    fun contentAlpha(fraction: Float): Float = ramp(fraction, 0.1f, 0.3f)

    /** 迷你条整条（含底色、标题、按钮）：终点极小窗口淡入淡出，避免透出残影 */
    fun miniAlpha(fraction: Float): Float = 1f - ramp(fraction, 0f, 0.08f)

    /** 迷你条自己的封面：飞行封面落地前全程隐藏，落地（f=0）才出现 → 不透视、不叠影 */
    fun miniCoverAlpha(fraction: Float): Float = if (fraction <= 0f) 1f else 0f

    fun contentRiseDp(fraction: Float): Float = (1f - fraction.coerceIn(0f, 1f)) * CONTENT_RISE_DP

    /** 底部控件位移：与面板同步，从屏幕底缘外升进来 / 收回去（不过冲） */
    fun controlsRiseDp(fraction: Float): Float = (1f - fraction.coerceIn(0f, 1f)) * CONTROLS_RISE_DP

    /** 面板顶部圆角：前 25% 长满，之后保持（手机屏幕本身是圆的，变直角违和） */
    fun sheetTopCornerDp(fraction: Float): Float =
        SHEET_CORNER_DP * ramp(fraction, 0f, SHEET_CORNER_RAMP)

    /**
     * 圆角缺口补底强度：面板顶贴到屏幕顶端时，圆角外侧两个小缺口会透出底层列表。
     * f≥[CORNER_FILL_FROM] 才补（中途仍要让圆角对列表可见），到位时补满。
     */
    fun topCornerFillAlpha(fraction: Float): Float = ramp(fraction, CORNER_FILL_FROM, 1f)

    /**
     * 过渡期间飞行封面在场，落地（f=1）后让位给封面页自己那张。
     * 两者在 f=1 时是同一矩形、同一张图 → 切换不可见；而封面页那张必须回到场上，
     * 否则左右滑翻页时飞行封面不会跟着走。
     */
    fun flyingCoverAlpha(fraction: Float): Float = if (fraction >= 1f) 0f else 1f

    /** 封面页自己的封面：与 [flyingCoverAlpha] 互补，只在落定后显示 */
    fun coverPageAlpha(fraction: Float): Float = if (fraction >= 1f) 1f else 0f

    /**
     * 封面页那张图是否在屏幕内。
     * 从歌词页起播（FR-D6a）时 page 0 被摆在屏幕左侧外；此时**不要**放飞行封面，
     * 否则会看到封面从条上飞到左边缘（见 `decisions/043`）。
     */
    fun coverRectOnScreen(full: Rect?, screenWidth: Float): Boolean =
        full != null && full.right > 1f && full.left < screenWidth - 1f

    /**
     * 封面行程：条上封面 top（大）减全屏封面 top（小）= 向下收起的正距离。
     * 锚点缺失或倒置时兜底 1px，绝不返回负数/0（否则 dy/travel 会把 progress 一帧打满；
     * 测试 app 首版就栽在这里：整页瞬间塌掉、松手反而弹回）。
     */
    fun coverTravelPx(miniTop: Float, fullTop: Float): Float = (miniTop - fullTop).coerceAtLeast(1f)

    enum class Release { EXPAND, COLLAPSE }

    /**
     * 松手判定：向下快滑（速度≥阈值）直接收起；否则看位移是否超过阈值。
     * velocityY 向下为正（Compose 坐标系）。travelPx = 封面从全屏位到条上位的行程。
     */
    fun decideRelease(
        progress: Float,
        velocityY: Float,
        travelPx: Float,
        thresholdPx: Float,
        flingPx: Float = FLING_VELOCITY_PX,
    ): Release {
        if (velocityY >= flingPx) return Release.COLLAPSE
        val draggedPx = (1f - progress.coerceIn(0f, 1f)) * travelPx
        return if (draggedPx >= thresholdPx) Release.COLLAPSE else Release.EXPAND
    }
}
