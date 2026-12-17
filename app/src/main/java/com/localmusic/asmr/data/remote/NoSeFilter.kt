package com.localmusic.asmr.data.remote

import java.text.Normalizer
import java.util.Locale

/**
 * 「无效果音」（下文简称"无SE"）判定 —— R19。
 *
 * 口径**照搬 asmr.one 官方前端**：2026-11-21 在用户浏览器里从 `js/app.c5f7e7ac.js`
 * 扒出两个函数（官方压缩后叫 `Na` / `Wa`），还原成可读的：

 * ```
 * 否定词   = no / cut / 无 / 無 / なし / less / カット
 * 效果音词 = se / 效果音 / 音效 / 効果音
 * 判定     = 同一个名字里「同时出现」任意一个否定词与任意一个效果音词（位置不限、不要求相邻）
 * ```
 *
 * 官方只拿它挑"智能路径"落在哪个文件夹（设置项 `sePreference`，默认开 = 优先进入有 SE 的那个），
 * **并没有"隐藏无SE"这个开关**；这里把同一套判定拿来给详情页打「无SE」标、
 * 并支撑设置页的"隐藏无效果音音频"（`docs/decisions/045`）。
 *
 * 与官方的**一处有意差异**：官方只看文件夹路径（`path.join("/")`），
 * 这里**连文件名一起看**——有些作品把标记只写在文件名上（`01-noSE-…mp3`），
 * 只看目录会漏判（用户 2026-11-21 反馈"遗漏可能很大"）。
 * 误判风险与推翻条件写在 `decisions/045`。
 */
object NoSeFilter {

    /** 官方否定词表，逐字照抄（不要"顺手补一个 off"，那会让口径和官方漂开） */
    private val NEGATIONS = listOf("no", "cut", "无", "無", "なし", "less", "カット")

    /** 官方效果音词表，逐字照抄 */
    private val SE_WORDS = listOf("se", "效果音", "音效", "効果音")

    /**
     * 这条音轨是不是"无效果音"版本。
     *
     * 只判音频：字幕/图片/MP4 没有"有没有效果音"这回事，返回 false。
     */
    fun isNoSe(track: FlatTrack): Boolean {
        if (track.kind != TrackKind.AUDIO) return false
        return isNoSeName(track.folderPath) || isNoSeName(track.title)
    }

    /**
     * 单个名字（某一段目录名，或一个文件名）是否命中"无SE"。
     *
     * 归一化只做两件事：NFKC（全角 `ＳＥ` → `SE`）与小写。
     * **不去空格、不拆分隔符**——官方也没做，多一层清洗就等于换了一套口径。
     */
    fun isNoSeName(raw: String): Boolean {
        if (raw.isBlank()) return false
        val name = normalize(raw)
        for (neg in NEGATIONS) {
            if (!name.contains(neg)) continue
            for (se in SE_WORDS) {
                if (name.contains(se)) return true
            }
        }
        return false
    }

    private fun normalize(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
}
