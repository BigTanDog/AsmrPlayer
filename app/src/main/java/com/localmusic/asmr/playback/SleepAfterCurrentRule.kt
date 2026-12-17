package com.localmusic.asmr.playback

/**
 * 「播完当前曲停止」的判定规则（PRD FR-P7 第二种模式）。
 *
 * 抽成纯函数是因为这里踩过两次坑，而两次都只能靠真机才发现：
 * 1. 最早用 `onMediaItemTransition` 判：单曲循环时曲目不变化，回调根本不触发，整首歌播完继续放；
 * 2. 后来改成"盯位置回绕"（`position + 1.5s < lastPosition`）：**往回拖进度条超过 1.5 秒**
 *    就会被当成播完，睡前倒回去重听一段直接被暂停。
 *
 * 正确判据只有一条：`AUTO_TRANSITION`（自动切下一首 / 单曲循环重来）**且**旧位置已在结尾附近。
 * 手动点「下一首」时旧位置在曲中，不满足；往回拖是 SEEK，从根上不会进来。
 */
internal object SleepAfterCurrentRule {

    /** 距结尾不足这个值算"播完了"。1 秒足够容纳各格式的尾巴，也不会盖住曲中的手动切歌 */
    const val NEAR_END_MS = 1_000L

    /**
     * @param oldDurationMs 旧曲时长，取自 `DurationCache`；`PositionInfo` 里没有时长字段。
     *        取不到（首次播放、时长解析失败）时按"自动切换即结束"处理——
     *        宁可多停一次，也不要出现"该停不停、睡着后被放一整夜"。
     */
    fun isFinished(
        autoTransition: Boolean,
        oldPositionMs: Long,
        oldDurationMs: Long?,
    ): Boolean {
        if (!autoTransition) return false
        if (oldDurationMs == null || oldDurationMs <= 0L) return true
        return oldPositionMs >= oldDurationMs - NEAR_END_MS
    }
}
