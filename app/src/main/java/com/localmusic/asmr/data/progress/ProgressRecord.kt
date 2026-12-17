package com.localmusic.asmr.data.progress

/**
 * 单条音频的播放进度（PRD §6.4：按音频记，不按作品记）。
 *
 * [mediaId] 是主键：本地用 `local:{rootKey}:{相对路径}`，在线用 `asmr:{hash}`。
 * **不能用 documentId 当主键**——换机、重新授权后它会变，进度会整体失联。
 */
data class ProgressRecord(
    val mediaId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val title: String = "",
)

/** 本地条目的进度主键；`rootKey` 取 `internal` / `sd`，用来区分两个授权根下的同名路径 */
fun progressKeyOf(rootKey: String, relativePath: String): String = "local:$rootKey:$relativePath"

/**
 * 是否值得弹「上次听到 xx:xx」。
 *
 * 抽成纯函数是因为这段判断错了会让睡前场景每首都弹一次：
 * - 开头几秒就退出的记录没有意义；
 * - 距结尾 10 秒内视为听完，重进应该从头（PRD §6.4）。
 */
object ResumeRules {

    /** 距结尾小于这个值算"已听完" */
    const val COMPLETE_MARGIN_MS = 10_000L

    /** 位置小于这个值不值得提示 */
    const val MIN_POSITION_MS = 5_000L

    fun shouldSuggest(record: ProgressRecord?): Boolean {
        if (record == null) return false
        if (record.positionMs < MIN_POSITION_MS) return false
        if (record.durationMs <= 0L) return true
        // PRD §6.4 的原文是「距结尾 < 10 秒视为已听完」，
        // 所以正好剩 10 秒时**还没听完**，仍然要提示——这里必须是 >=，写 > 就少一秒。
        return record.durationMs - record.positionMs >= COMPLETE_MARGIN_MS
    }
}
