package com.localmusic.asmr.data.remote

/**
 * 字幕与音频的匹配（TDD §10.1 的落地）。
 *
 * 四级顺序，命中即止；**只在同一 `folderPath` 内匹配**——
 * 跨目录同名（`mp3/01.mp3` 与 `特典/mp3/01.mp3`）才是真歧义，那种情况直接不参与。
 */
object LyricResolver {

    private val ZH_MARKS = listOf("zh", "chs", "简体", "中文", "汉化")

    /**
     * 判断"有没有语言标记"要用**更宽的集合**：只看中文标记，
     * `01.mp3.ja.vtt` 会被当成"无标记"，结果把日文原稿当成通用版返回。
     */
    private val ANY_LANG_MARKS = ZH_MARKS + listOf("cht", "ja", "jp", "en", "繁體", "日本語", "英语")

    fun resolve(audio: FlatTrack, all: List<FlatTrack>): FlatTrack? {
        val subs = all.filter {
            it.kind == TrackKind.SUBTITLE && it.folderPath == audio.folderPath
        }
        if (subs.isEmpty()) return null

        val stem = audio.title.substringBeforeLast('.')

        fun pick(name: String): FlatTrack? {
            val hits = subs.filter { it.title.equals(name, ignoreCase = true) }
            return if (hits.isEmpty()) null else preferLanguage(hits)
        }

        return pick("${audio.title}.vtt")
            ?: pick("$stem.vtt")
            ?: pick("${audio.title}.lrc")
            ?: pick("$stem.lrc")
    }

    /**
     * 同一级出现多个候选 = 多语言变体，收敛成唯一一个，**不能返回 null**
     * （否则正常的多语言作品会全被判成无歌词）。
     */
    fun preferLanguage(hits: List<FlatTrack>): FlatTrack {
        if (hits.size == 1) return hits.first()
        val zh = hits.firstOrNull { candidate ->
            ZH_MARKS.any { mark -> candidate.title.contains(mark, ignoreCase = true) }
        }
        if (zh != null) return zh
        // 没有任何语言标记的那个通常是通用版；都带标记时取名字最短的
        val plain = hits.firstOrNull { candidate ->
            ANY_LANG_MARKS.none { mark -> candidate.title.contains(mark, ignoreCase = true) }
        }
        return plain ?: hits.minBy { it.title.length }
    }
}
