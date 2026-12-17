package com.localmusic.asmr.playback

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * 只在 debuggable 包上生效的「断流开关」。
 *
 * 为什么需要它：候选链降级（`onPlayerError` → 换下一级 → seek 回原位）从 S4 就写好了，
 * 但手上没有会 404 的在线地址，三个阶段都没在真机上走过这条路径。
 * 这里把第 1 级候选换成必然失败的地址，让降级路径可被真实触发与观测。
 *
 * **release 包上恒为关闭**：`FLAG_DEBUGGABLE` 在 release 构建里不存在，
 * [enabled] 直接返回 false，不留可被利用的后门（S5 计划 §8）。
 */
object DebugStream {

    /** 必然连不上：本机 9 端口没有监听，且 https 握手也会失败 */
    const val BROKEN_URL = "https://127.0.0.1:9/broken.mp3"

    @Volatile
    var breakFirstCandidate: Boolean = false

    fun available(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    fun enabled(context: Context): Boolean = available(context) && breakFirstCandidate

    fun toggle(): Boolean {
        breakFirstCandidate = !breakFirstCandidate
        return breakFirstCandidate
    }
}
