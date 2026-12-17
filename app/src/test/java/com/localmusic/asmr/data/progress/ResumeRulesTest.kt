package com.localmusic.asmr.data.progress

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「要不要弹继续播放」的判断错了会让睡前场景每首都弹一次，
 * 所以把边界钉死在单测里（decision 007 / PRD §6.4）。
 */
class ResumeRulesTest {

    private fun record(position: Long, duration: Long) = ProgressRecord(
        mediaId = "local:internal:a.flac",
        positionMs = position,
        durationMs = duration,
        updatedAt = 0L,
        title = "a",
    )

    @Test
    fun noRecordMeansNoSuggestion() {
        assertFalse(ResumeRules.shouldSuggest(null))
    }

    @Test
    fun tooEarlyPositionIsIgnored() {
        assertFalse(ResumeRules.shouldSuggest(record(position = 3_000, duration = 600_000)))
    }

    @Test
    fun middlePositionSuggests() {
        assertTrue(ResumeRules.shouldSuggest(record(position = 60_000, duration = 600_000)))
    }

    @Test
    fun nearEndIsTreatedAsFinished() {
        // 距结尾 9 秒，视为听完，重进应该从头
        assertFalse(ResumeRules.shouldSuggest(record(position = 591_000, duration = 600_000)))
    }

    @Test
    fun exactlyAtMarginStillSuggests() {
        assertTrue(ResumeRules.shouldSuggest(record(position = 590_000, duration = 600_000)))
    }

    @Test
    fun unknownDurationStillSuggests() {
        assertTrue(ResumeRules.shouldSuggest(record(position = 60_000, duration = 0)))
    }

    @Test
    fun progressKeyFormat() {
        assertEquals(
            "local:internal:RJ01053742/音声/1.测试.flac",
            progressKeyOf("internal", "RJ01053742/音声/1.测试.flac"),
        )
    }
}
