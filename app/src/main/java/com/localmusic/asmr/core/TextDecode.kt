package com.localmusic.asmr.core

import java.nio.charset.Charset

/**
 * 字幕文本解码：**线上和本地共用这一份**。
 *
 * 先说清楚为什么要容错：日文作品多为 UTF-8，但也有 GBK 老资源，还有带 BOM 的。
 * 一律先看 BOM，再试 UTF-8；替换字符超过 2% 就退回 GBK。
 */
object TextDecode {

    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        val utf8 = String(bytes, Charsets.UTF_8)
        val bad = utf8.count { it == '\uFFFD' }
        if (bad * 50 <= utf8.length) return utf8

        return runCatching { String(bytes, Charset.forName("GBK")) }.getOrDefault(utf8)
    }
}
