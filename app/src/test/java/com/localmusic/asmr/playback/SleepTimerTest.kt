package com.localmusic.asmr.playback

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 睡眠定时是纯协程逻辑，用虚拟时间就能把「5 秒淡出」跑完，
 * 不必真的等 15 分钟，也不必靠人耳判断尾部有没有"咔"的一声。
 *
 * 2026-11-21 用户把淡出从 30 秒改成 **结束前 5 秒**（`FADE_MS = 5_000`），
 * 下面每条都用 1 分钟定时：淡出起点 = 55 秒。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerTest {

    @Test
    fun doesNotFadeBeforeTheLastFiveSeconds() = runTest {
        val volumes = mutableListOf<Float>()
        val timer = SleepTimer(this) { testScheduler.currentTime }
        timer.startMinutes(1, fade = { volumes += it }, onFinish = {})

        // 1 分钟定时 → 55 秒才开始淡；50 秒时一步都不该有（旧口径 30 秒会在这里已经开始）
        advanceTimeBy(50_000)
        assertTrue("淡出不该这么早开始", volumes.isEmpty())

        timer.cancel()
    }

    @Test
    fun fadesDownToZeroThenFinishes() = runTest {
        val volumes = mutableListOf<Float>()
        var finished = false
        val timer = SleepTimer(this) { testScheduler.currentTime }
        timer.startMinutes(1, fade = { volumes += it }, onFinish = { finished = true })

        advanceTimeBy(56_000)          // 越过淡出起点（55 秒）
        assertTrue(volumes.isNotEmpty())
        assertTrue(volumes.last() in 0f..0.99f)

        advanceTimeBy(6_000)           // 跑完 25 步淡出 + 120ms 收尾
        assertEquals("最后一步必须真的落到 0", 0f, volumes.last(), 0.0001f)
        assertTrue(finished)
    }

    @Test
    fun fadeTakesAboutFiveSeconds() = runTest {
        val volumes = mutableListOf<Float>()
        val timer = SleepTimer(this) { testScheduler.currentTime }
        timer.startMinutes(1, fade = { volumes += it }, onFinish = {})

        // 54 秒时还没开始，62 秒时（结束 2 秒后）必然已经落到 0
        advanceTimeBy(54_000)
        assertTrue("54 秒时不该开始淡出", volumes.isEmpty())
        advanceTimeBy(8_000)
        assertEquals(0f, volumes.last(), 0.0001f)

        timer.cancel()
    }

    @Test
    fun cancelRestoresVolumeWhenFadeIsHalfway() = runTest {
        var volume = 1f
        val timer = SleepTimer(this) { testScheduler.currentTime }
        timer.startMinutes(1, fade = { volume = it }, onFinish = {})

        advanceTimeBy(57_500)          // 淡出进行到一半（55–60 秒之间）
        assertTrue("此时音量应该被压低", volume < 1f)

        timer.cancel()
        assertEquals("取消定时必须把音量还回去", 1f, volume, 0.0001f)
    }

    @Test
    fun restartingCancelsThePreviousTimer() = runTest {
        val volumes = mutableListOf<Float>()
        var finished = false
        val timer = SleepTimer(this) { testScheduler.currentTime }

        timer.startMinutes(1, fade = { volumes += it }, onFinish = { finished = true })
        advanceTimeBy(40_000)
        timer.startMinutes(1, fade = { volumes += it }, onFinish = { finished = true })

        advanceTimeBy(30_000)
        assertFalse("上一轮不该继续跑", finished)

        timer.cancel()
    }
}
