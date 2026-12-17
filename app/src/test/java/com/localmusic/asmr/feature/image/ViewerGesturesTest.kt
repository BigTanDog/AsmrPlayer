package com.localmusic.asmr.feature.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 查看器手势判据。
 *
 * 只测「该不该退出」「算不算放大」这两条——**事件到底分给谁**由"挂哪套 modifier"决定，
 * 在这里造一个 `ownerOf()` 只会让人以为运行时真有调度层。
 */
class ViewerGesturesTest {

    private val threshold = 72f

    @Test
    fun oneX向下拖过阈值就退出() {
        assertTrue(ViewerGestures.shouldDismiss(scale = 1f, totalDy = 300f, thresholdPx = threshold))
    }

    @Test
    fun 不足阈值不退出() {
        assertFalse(ViewerGestures.shouldDismiss(scale = 1f, totalDy = 71f, thresholdPx = threshold))
    }

    @Test
    fun 向上拖永不退出() {
        assertFalse(ViewerGestures.shouldDismiss(scale = 1f, totalDy = -400f, thresholdPx = threshold))
    }

    /** 放大后纵向手势是平移，不是退出。这条错了会变成"放大看细节时一划就关掉"。 */
    @Test
    fun 放大状态下拖到底也不退出() {
        assertFalse(ViewerGestures.shouldDismiss(scale = 2.5f, totalDy = 999f, thresholdPx = threshold))
    }

    /**
     * 1.005 ≈ 1：手指微抖会让 scale 在 1.0 附近跳。
     * 用 `> 1f` 判定会反复切换 `userScrollEnabled`，表现为"翻页偶尔卡一下"。
     */
    @Test
    fun 微抖仍算一倍() {
        assertFalse(ViewerGestures.isZoomed(1.005f))
        assertTrue(ViewerGestures.isZoomed(1.02f))
    }

    @Test
    fun 跟手时淡出上限是四分之一() {
        assertEquals(1f, ViewerGestures.backdropAlpha(0f, threshold), 0.0001f)
        assertEquals(0.75f, ViewerGestures.backdropAlpha(threshold * 3f, threshold), 0.0001f)
    }
}
