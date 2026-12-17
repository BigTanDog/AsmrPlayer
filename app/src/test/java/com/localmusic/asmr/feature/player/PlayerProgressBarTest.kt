package com.localmusic.asmr.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 播放页细线进度条的换算函数（S6 用户反馈 #3 的防复发物）。
 *
 * 那个 bug 的表面现象是"点空白跳到别的作品"，根因是 M3 `Slider` 43dp 触摸区 +
 * "点哪跳哪"。现在换成自绘条、只有拖动才 seek，于是换算函数成了唯一入口：
 * 越界、宽度未知、时长未知这三种边界必须锁死，否则以后换实现没人拦得住。
 */
class PlayerProgressBarTest {

    private val width = 1080

    @Test
    fun fractionAtLeftEdgeIsZero() {
        assertEquals(0f, seekFraction(0f, width), 0f)
    }

    @Test
    fun fractionAtMiddleIsHalf() {
        assertEquals(0.5f, seekFraction(540f, width), 0f)
    }

    @Test
    fun fractionAtRightEdgeIsOne() {
        assertEquals(1f, seekFraction(1080f, width), 0f)
    }

    @Test
    fun fractionBeyondRightEdgeClampsToOne() {
        // 手指滑出控件右边界后仍会继续收到事件，不能算出 >1
        assertEquals(1f, seekFraction(2_000f, width), 0f)
    }

    @Test
    fun fractionLeftOfOriginClampsToZero() {
        assertEquals(0f, seekFraction(-120f, width), 0f)
    }

    @Test
    fun unknownWidthYieldsZero() {
        // onSizeChanged 还没回调：宁可不动，也不能算出 NaN/Infinity
        assertEquals(0f, seekFraction(300f, 0), 0f)
    }

    @Test
    fun negativeWidthYieldsZero() {
        assertEquals(0f, seekFraction(300f, -1), 0f)
    }

    @Test
    fun halfFractionOfMinuteIsThirtySeconds() {
        assertEquals(30_000L, seekTargetMs(0.5f, 60_000L))
    }

    @Test
    fun zeroFractionStaysAtStart() {
        assertEquals(0L, seekTargetMs(0f, 60_000L))
    }

    @Test
    fun fullFractionLandsExactlyOnDuration() {
        // 落在末尾是允许的（相当于拖到底），但不能超过 duration，否则播放器会立刻切下一首
        assertEquals(60_000L, seekTargetMs(1f, 60_000L))
    }

    @Test
    fun fractionAboveOneClampsToDuration() {
        assertEquals(60_000L, seekTargetMs(1.4f, 60_000L))
    }

    @Test
    fun negativeFractionClampsToZero() {
        assertEquals(0L, seekTargetMs(-0.2f, 60_000L))
    }

    @Test
    fun unknownDurationYieldsZero() {
        // duration 未知（直播/未解析完）时不动进度
        assertEquals(0L, seekTargetMs(0.5f, 0L))
    }

    @Test
    fun negativeDurationYieldsZero() {
        assertEquals(0L, seekTargetMs(0.5f, -1_000L))
    }

    @Test
    fun fractionTruncatesInsteadOfRounding() {
        assertEquals(333L, seekTargetMs(0.333f, 1_000L))
    }
}
