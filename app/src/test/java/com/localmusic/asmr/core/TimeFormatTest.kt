package com.localmusic.asmr.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PRD §6.6 的正反例。
 *
 * 反例部分（fourMinutesFortyOne vs fourHoursFortyOneMinutes）是这条需求真正的红线：
 * `4:41` 只能是 4 分 41 秒，4 小时 41 分必须带小时段。
 */
class TimeFormatTest {

    @Test
    fun zeroIsZeroMinuteZeroSecond() {
        assertEquals("0:00", fmtDuration(0L))
    }

    @Test
    fun subSecondIsTruncated() {
        assertEquals("0:00", fmtDuration(999L))
    }

    @Test
    fun underOneMinutePadsSeconds() {
        assertEquals("0:59", fmtDuration(59_000L))
    }

    @Test
    fun exactMinuteHasPaddedSeconds() {
        assertEquals("1:00", fmtDuration(60_000L))
    }

    @Test
    fun fourMinutesFortyOneIsShortForm() {
        // 4 分 41 秒 —— 短格式，不带小时段
        assertEquals("4:41", fmtDuration(281_000L))
    }

    @Test
    fun justUnderOneHourStaysShortForm() {
        assertEquals("59:59", fmtDuration(3_599_000L))
    }

    @Test
    fun exactHourSwitchesToLongForm() {
        assertEquals("1:00:00", fmtDuration(3_600_000L))
    }

    @Test
    fun fourHoursFortyOneMinutesIsLongForm() {
        // 4 小时 41 分 7 秒 —— 必须写成 4:41:07，不能退化成 4:41
        assertEquals("4:41:07", fmtDuration(16_867_000L))
    }

    @Test
    fun twoDigitHoursDoNotBreakPadding() {
        assertEquals("10:00:00", fmtDuration(36_000_000L))
    }

    @Test
    fun negativeDurationIsClampedToZero() {
        // 播放器在 seek 边界上可能给出负数，不能显示成 "0:-1"
        assertEquals("0:00", fmtDuration(-5_000L))
    }
}
