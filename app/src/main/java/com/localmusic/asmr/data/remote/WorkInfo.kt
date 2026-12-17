package com.localmusic.asmr.data.remote

import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.data.remote.dto.WorkDto
import java.util.Locale

/**
 * 「复制全部信息」（PRD FR-D8）的字段拼装。
 *
 * 只产出 `(字段, 值)`，**标签文案由 UI 用 `stringResource` 取**——
 * 纯函数里写中文就把文案又撒回代码里了（TDD §11.9）。
 */
enum class WorkField {
    TITLE,
    CIRCLE,
    VAS,
    RJ,
    RATE,
    REVIEWS,
    DOWNLOADS,
    RELEASE,
    DURATION,
    TAGS,
    LINK,
}

data class WorkInfoLine(val field: WorkField, val value: String)

object WorkInfo {

    /**
     * 空字段直接不出现。
     *
     * 早期版本的「复制全部」会把 `社团: null` 一起粘出去，看起来像程序出错，
     * 所以这里用 takeIf/isNotBlank 逐个挡掉。
     */
    fun lines(work: WorkDto): List<WorkInfoLine> = buildList {
        work.title?.takeIf { it.isNotBlank() }?.let { add(WorkInfoLine(WorkField.TITLE, it)) }
        work.name?.takeIf { it.isNotBlank() }?.let { add(WorkInfoLine(WorkField.CIRCLE, it)) }

        val vas = work.vas.orEmpty().mapNotNull { it.name?.takeIf { name -> name.isNotBlank() } }
        if (vas.isNotEmpty()) add(WorkInfoLine(WorkField.VAS, vas.joinToString("、")))

        work.source_id?.takeIf { it.isNotBlank() }?.let { add(WorkInfoLine(WorkField.RJ, it)) }
        if (work.rate_average_2dp > 0) {
            add(WorkInfoLine(WorkField.RATE, String.format(Locale.US, "%.2f", work.rate_average_2dp)))
        }
        if (work.review_count > 0) add(WorkInfoLine(WorkField.REVIEWS, work.review_count.toString()))
        if (work.dl_count > 0) add(WorkInfoLine(WorkField.DOWNLOADS, work.dl_count.toString()))
        work.release?.takeIf { it.isNotBlank() }?.let { add(WorkInfoLine(WorkField.RELEASE, it)) }
        if (work.duration > 0) add(WorkInfoLine(WorkField.DURATION, fmtDuration(work.duration * 1000)))

        val tags = work.tags.orEmpty().mapNotNull { it.name?.takeIf { name -> name.isNotBlank() } }
        if (tags.isNotEmpty()) add(WorkInfoLine(WorkField.TAGS, tags.joinToString("、")))
        add(WorkInfoLine(WorkField.LINK, link(work)))
    }

    /**
     * 来源链接。
     *
     * 优先用 RJ 号（站点上人类可读的地址就是 `/work/RJxxxx`），没有 RJ 才退回内部 id。
     * **这条格式没在真机上验证过**（PC 访问不了 asmr.one，见 HANDOVER §8），
     * 首次联网确认后如不一致，只改这一个函数。
     */
    fun link(work: WorkDto): String {
        val rj = work.source_id?.takeIf { it.startsWith("RJ", ignoreCase = true) }
        return if (rj != null) {
            "https://asmr.one/work/$rj"
        } else {
            "https://asmr.one/work/${work.id}"
        }
    }

    /** 供「一键复制全部」使用；[labelOf] 由 UI 传入，保证文案单一来源 */
    fun format(work: WorkDto, labelOf: (WorkField) -> String): String =
        lines(work).joinToString("\n") { "${labelOf(it.field)}: ${it.value}" }

    /** 单独复制某一行 */
    fun formatLine(line: WorkInfoLine, labelOf: (WorkField) -> String): String =
        "${labelOf(line.field)}: ${line.value}"
}
