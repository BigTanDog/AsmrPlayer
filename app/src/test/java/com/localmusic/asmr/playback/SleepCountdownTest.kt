package com.localmusic.asmr.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R13 回归：弹窗开着不动时，剩余的秒数也必须自己往下走。
 *
 * 缺陷现场（2026-11-09）：倒计时只在弹窗首次组合时算一次，之后没有重组，
 * 「将在 14:06 后停止」冻住；退出再进才跳一次。这个用例把「每秒递减」钉在 Flow 上，
 * 用虚拟时间跑，不必真等 15 分钟。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SleepCountdownTest {

    @Test
    fun remainingDropsEverySecondWithoutReopening() = runTest {
        val values = mutableListOf<Long?>()
        val job = launch {
            sleepCountdown(90_000L, now = { testScheduler.currentTime }).collect { values += it }
        }

        runCurrent()
        assertEquals("打开弹窗时应立刻给出剩余", 90_000L, values.last())

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals("1 秒后必须变成 89 秒，不能冻住", 89_000L, values.last())

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(88_000L, values.last())

        job.cancel()
    }

    @Test
    fun stopsAtZeroThenCompletes() = runTest {
        val values = mutableListOf<Long?>()
        val job = launch {
            sleepCountdown(2_000L, now = { testScheduler.currentTime }).collect { values += it }
        }

        advanceTimeBy(2_000)
        runCurrent()
        assertEquals("到点显示 0", 0L, values.last())
        assertTrue("到 0 后应结束，不能继续发负数", job.isCompleted)

        job.cancel()
    }

    @Test
    fun noTimerEmitsNullOnce() = runTest {
        val values = mutableListOf<Long?>()
        sleepCountdown(null).collect { values += it }

        assertEquals(listOf<Long?>(null), values)
    }
}
