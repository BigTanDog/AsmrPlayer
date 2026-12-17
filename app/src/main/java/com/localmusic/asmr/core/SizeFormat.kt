package com.localmusic.asmr.core

import java.util.Locale

/**
 * 文件体积格式化（PRD §6.6）：1024 进制，保留一位小数，整数不显示 `.0`。
 *
 * `860 MB` / `4.1 GB` 都合法，`860.0 MB` 不合法——文档给的示例就是 `860 MB`。
 */
fun fmtSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    if (bytes < 1024L) return "$bytes B"

    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < UNITS.lastIndex) {
        value /= 1024.0
        unit++
    }
    val text = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
    return "$text ${UNITS[unit]}"
}

private val UNITS = listOf("B", "KB", "MB", "GB", "TB")
