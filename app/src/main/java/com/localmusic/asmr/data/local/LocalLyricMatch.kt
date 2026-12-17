package com.localmusic.asmr.data.local

/**
 * 本地字幕匹配（PRD §6.2 / TDD §10.1 在文件系统上的同一套规则）。
 *
 * 与在线共用四级顺序，**只在同一目录内匹配**：
 * `音频名.vtt` → `音频去扩展名.vtt` → `音频名.lrc` → `音频去扩展名.lrc`。
 *
 * 实测样本：`01：プロローグ.mp3` 与 `01：プロローグ.mp3.lrc` 同目录并列，
 * 命中第一级，所以**文件名里的全角冒号、日文、空格都不需要特殊处理**。
 */
object LocalLyricMatch {

    /**
     * @param audioName 音频文件名（含扩展名）
     * @param subtitleNames 同目录下所有字幕文件名
     * @return 命中的字幕文件名；没有则 null
     */
    fun pick(audioName: String, subtitleNames: List<String>): String? {
        if (subtitleNames.isEmpty()) return null
        val lower = subtitleNames.map { it to it.lowercase() }
        val stem = audioName.substringBeforeLast('.')

        fun find(target: String): String? =
            lower.firstOrNull { it.second == target.lowercase() }?.first

        return find("$audioName.vtt")
            ?: find("$stem.vtt")
            ?: find("$audioName.lrc")
            ?: find("$stem.lrc")
    }
}
