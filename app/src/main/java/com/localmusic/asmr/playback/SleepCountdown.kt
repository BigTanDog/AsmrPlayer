package com.localmusic.asmr.playback

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * 睡眠定时弹窗里「将在 14:06 后停止」的秒表。
 *
 * R13 修复的缺陷：那行文本原来只在弹窗首次组合时算一次剩余时间，之后没有任何 state
 * 变化，Compose 不会重组，数字就冻住了；退出再进才重算一次。
 * 把「每秒重算」独立成 Flow：UI 收集它负责重组，单测用虚拟时间就能证明它在走。
 *
 * 语义：`activeUntil == null` 发一个 `null` 就结束；否则每秒发一次剩余毫秒，
 * 剩余到 0 时发 `0` 后结束（不发负数）。
 * 时钟可注入，与 [SleepTimer] 保持一致，便于单测。
 */
fun sleepCountdown(
    activeUntil: Long?,
    now: () -> Long = { SystemClock.elapsedRealtime() },
): Flow<Long?> = flow {
    if (activeUntil == null) {
        emit(null)
        return@flow
    }
    while (true) {
        val remaining = (activeUntil - now()).coerceAtLeast(0L)
        emit(remaining)
        if (remaining == 0L) return@flow
        delay(TICK_MS)
    }
}

private const val TICK_MS = 1_000L
