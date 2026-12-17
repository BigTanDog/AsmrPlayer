package com.localmusic.asmr.core

/**
 * 全工程唯一的时长格式化入口（PRD §6.6）。
 *
 * 不足 1 小时用 `M:SS`，满 1 小时用 `H:MM:SS`。
 * 红线：`4:41` 只能表示 4 分 41 秒；4 小时 41 分必须显示为 `4:41:07`。
 *
 * 禁止在别处自己拼时长字符串——正是没有统一入口，草稿里才同时出现过
 * `4:41` / `4h41m` / `41:07` 三种写法。
 */
fun fmtDuration(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "$hours:${pad2(minutes)}:${pad2(seconds)}"
    } else {
        "$minutes:${pad2(seconds)}"
    }
}

private fun pad2(value: Long): String = if (value < 10) "0$value" else value.toString()
