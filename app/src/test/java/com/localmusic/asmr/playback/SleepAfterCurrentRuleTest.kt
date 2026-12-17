package com.localmusic.asmr.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「播完当前曲停止」的判据（S5 修复轮 #1 的回归测试）。
 *
 * 原实现用"位置回绕"（`position + 1.5s < lastPosition`）判结束，
 * 结果**往回拖进度条超过 1.5 秒就会暂停**——本文件第二条用例就是那个缺陷。
 */
class SleepAfterCurrentRuleTest {

    private val duration = 300_000L

    @Test
    fun autoTransitionNearEndStops() {
        assertTrue(
            SleepAfterCurrentRule.isFinished(
                autoTransition = true,
                oldPositionMs = duration - 200,
                oldDurationMs = duration,
            )
        )
    }

    @Test
    fun seekingBackwardsNeverStops() {
        // 往回拖 60 秒：不是自动切换，绝不能当成播完
        assertFalse(
            SleepAfterCurrentRule.isFinished(
                autoTransition = false,
                oldPositionMs = 240_000,
                oldDurationMs = duration,
            )
        )
    }

    @Test
    fun manualNextInTheMiddleDoesNotStop() {
        // 用户手动点下一首时旧位置在曲中（不是自然播完）
        assertFalse(
            SleepAfterCurrentRule.isFinished(
                autoTransition = true,
                oldPositionMs = 30_000,
                oldDurationMs = duration,
            )
        )
    }

    @Test
    fun unknownDurationFallsBackToStopping() {
        // 拿不到时长时宁可停：不停会导致"睡着后被放一整夜"
        assertTrue(
            SleepAfterCurrentRule.isFinished(
                autoTransition = true,
                oldPositionMs = 1_000,
                oldDurationMs = null,
            )
        )
        assertTrue(
            SleepAfterCurrentRule.isFinished(
                autoTransition = true,
                oldPositionMs = 1_000,
                oldDurationMs = 0L,
            )
        )
    }
}
