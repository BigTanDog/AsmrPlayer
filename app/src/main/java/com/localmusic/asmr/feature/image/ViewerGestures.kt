package com.localmusic.asmr.feature.image

/**
 * 查看器的手势判据（S7 计划 §5.2）。
 *
 * **这里只管"该不该退出"，不管"事件分给谁"**：手势的抢占在 Compose 里由
 * "挂哪套 modifier"决定（1 倍挂纵向退出、放大挂 transform、pager 只在 1 倍可滑），
 * 写一个 `ownerOf()` 之类的函数只会让人误以为运行时真有一层调度。
 *
 * 两个阈值都有原因：
 * - `ZOOM_EPSILON = 1.01`：手指微抖会让 scale 在 1.0 附近跳，用 `> 1f` 判定会反复切换
 *   `userScrollEnabled`，表现为"翻页偶尔卡住一下"；
 * - 退出阈值沿用播放页的 72dp（`PlayerScreen.kt:68`），两个"下滑关闭"的手感必须一致。
 */
object ViewerGestures {

    const val ZOOM_EPSILON = 1.01f

    /** 缩放上限。再大只是像素块，且 4 倍已经能看清特典插画的细节。 */
    const val MAX_SCALE = 4f

    const val DISMISS_THRESHOLD_DP = 72f

    fun isZoomed(scale: Float): Boolean = scale > ZOOM_EPSILON

    /**
     * 松手时该不该关闭。
     *
     * @param totalDy 累计向下的位移（px），向上拖为负
     */
    fun shouldDismiss(scale: Float, totalDy: Float, thresholdPx: Float): Boolean =
        !isZoomed(scale) && totalDy > thresholdPx

    /** 跟手时的整体淡化比例：`1.0 → 0.75`，不要黑到看不见图 */
    fun backdropAlpha(offsetPx: Float, thresholdPx: Float): Float {
        if (thresholdPx <= 0f) return 1f
        val progress = (offsetPx / thresholdPx).coerceIn(0f, 1f)
        return 1f - 0.25f * progress
    }
}
