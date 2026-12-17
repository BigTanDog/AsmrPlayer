package com.localmusic.asmr.data.remote

import com.localmusic.asmr.data.remote.dto.TagDto
import com.localmusic.asmr.data.remote.dto.VaDto
import com.localmusic.asmr.data.remote.dto.WorkDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkInfoTest {

    private fun work() = WorkDto(
        id = 1699648,
        title = "テスト作品",
        name = "無糖コーラ",
        source_id = "RJ01707990",
        rate_average_2dp = 4.81,
        review_count = 12,
        dl_count = 6783,
        release = "2026-10-01",
        duration = 8327,
        vas = listOf(VaDto(name = "伊ヶ崎綾香"), VaDto(name = null)),
        tags = listOf(TagDto(name = "淫語"), TagDto(name = null), TagDto(name = "青梅竹马")),
    )

    private val labels: (WorkField) -> String = { it.name }

    @Test
    fun allFieldsPresentWhenDataComplete() {
        val fields = WorkInfo.lines(work()).map { it.field }
        assertEquals(WorkField.values().toList(), fields)
    }

    @Test
    fun missingValuesAreSkipped() {
        val bare = WorkDto(id = 1)
        val fields = WorkInfo.lines(bare).map { it.field }
        // 只保留必然会有的来源链接，其余空字段都不出现
        assertEquals(listOf(WorkField.LINK), fields)
        assertFalse(WorkInfo.format(bare, labels).contains("null"))
    }

    @Test
    fun rateUsesTwoDecimals() {
        val rate = WorkInfo.lines(work()).first { it.field == WorkField.RATE }
        assertEquals("4.81", rate.value)
    }

    @Test
    fun durationUsesUnifiedFormatter() {
        val duration = WorkInfo.lines(work()).first { it.field == WorkField.DURATION }
        // 8327 秒 = 2 小时 18 分 47 秒，必须写成 H:MM:SS（PRD §6.6 红线）
        assertEquals("2:18:47", duration.value)
    }

    @Test
    fun rjNumberWinsForLink() {
        assertEquals("https://asmr.one/work/RJ01707990", WorkInfo.link(work()))
    }

    @Test
    fun linkFallsBackToInternalId() {
        assertEquals("https://asmr.one/work/42", WorkInfo.link(WorkDto(id = 42)))
    }

    @Test
    fun joinedListsUseSeparator() {
        val vas = WorkInfo.lines(work()).first { it.field == WorkField.VAS }
        val tags = WorkInfo.lines(work()).first { it.field == WorkField.TAGS }
        assertEquals("伊ヶ崎綾香", vas.value)
        assertEquals("淫語、青梅竹马", tags.value)
    }

    @Test
    fun formatPutsOneFieldPerLine() {
        val text = WorkInfo.format(work(), labels)
        val lines = text.lines()
        assertEquals(WorkInfo.lines(work()).size, lines.size)
        assertTrue(lines.first().startsWith("TITLE: "))
    }
}
