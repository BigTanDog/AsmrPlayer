package com.localmusic.asmr.playback

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 睡眠定时（PRD FR-P7）。跑在应用作用域里，说明见 `docs/decisions/006`。
 *
 * 淡出必须**最后一步真的落到 0** 再暂停：少这一步，尾部会是 0.033 的音量，
 * 耳机里能听到"咔"的一声。
 *
 * 淡出时长 **5 秒**（2026-11-21 用户改口径，原来 30 秒）：30 秒的尾巴太长，
 * 提前半分钟声音就开始变小，听着像"播放器坏了"而不是"要睡了"。
 *
 * 时钟可注入（[now]），这样"5 秒淡出"能用虚拟时间跑单测，不必真等 15 分钟。
 */
class SleepTimer(
    private val scope: CoroutineScope,
    private val now: () -> Long = { SystemClock.elapsedRealtime() },
) {

    private var job: Job? = null

    /** 取消时用来把音量还原；淡出到一半被打断，声音会永远停在半低 */
    private var restoreVolume: (() -> Unit)? = null

    private val _activeUntil = MutableStateFlow<Long?>(null)

    /** 结束时刻（毫秒时间戳），null 表示未启用 */
    val activeUntil: StateFlow<Long?> = _activeUntil.asStateFlow()

    val isActive: Boolean get() = job?.isActive == true

    fun startMinutes(minutes: Int, fade: (Float) -> Unit, onFinish: () -> Unit) {
        cancel()   // 会顺带还原上一轮可能残留的音量
        val totalMs = minutes * 60_000L
        _activeUntil.value = now() + totalMs
        restoreVolume = { fade(1f) }

        job = scope.launch {
            delay((totalMs - FADE_MS).coerceAtLeast(0L))
            for (step in 1..FADE_STEPS) {
                fade(1f - step.toFloat() / FADE_STEPS)
                delay(FADE_MS / FADE_STEPS)
            }
            fade(0f)
            delay(120)                       // 等音量真正生效，再暂停
            restoreVolume = null             // 正常结束由 onFinish 负责还原音量
            _activeUntil.value = null
            job = null
            onFinish()
        }
    }

    fun cancel() {
        val wasActive = job != null
        job?.cancel()
        job = null
        _activeUntil.value = null
        if (wasActive) {
            restoreVolume?.invoke()
        }
        restoreVolume = null
    }

    private companion object {
        /** 结束前 5 秒开始降（原 30 秒，2026-11-21 用户改） */
        const val FADE_MS = 5_000L

        /** 25 步 × 200ms：5 秒里每 0.2 秒降一步，听不出台阶 */
        const val FADE_STEPS = 25
    }
}
