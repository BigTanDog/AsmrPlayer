package com.localmusic.asmr.feature.online

import androidx.annotation.StringRes
import com.localmusic.asmr.R

/**
 * 在线搜索模式（R20）：对应 asmr.one 前端的特殊关键词语法。
 *
 * 语法是**路径段里的整串文本**（不是查询参数），例如 `/api/search/$tag:后宫$`。
 * 实测（2026-11-21，`pagination.totalCount`）：
 * `$tag:后宫$` = 1219、裸词「后宫」 = 1293、`$tagw:后宫$` = 1599、
 * `$circle:アトリエメール$` = 92、`$va:伊ヶ崎綾香$` = 600、写错标签名 = 0。
 * 结论：**接口层不用改**，发请求前把用户输入包成这个形状即可。
 *
 * 两条用户口径：
 * 1. 输入框里**只显示用户打的字**，`$tag:` 前缀不进输入框（`decisions/046`）；
 * 2. 多关键词用空格分隔（备选需求）：逐词包前缀，`后宫 女仆` → `$tag:后宫$ $tag:女仆$`，
 *    接口按"与"处理（实测 85 条）。
 *
 * 纯函数、无 Android 依赖（只有 `@StringRes` 引用），可直接单测。
 */
enum class SearchMode(
    /** 发请求时用的前缀；null = 不加前缀（普通模糊搜索） */
    val prefix: String?,
    @StringRes val labelRes: Int,
    /** 输入框占位文案：写得越具体，用户越少打出 0 结果 */
    @StringRes val hintRes: Int,
) {
    KEYWORD(null, R.string.online_mode_keyword, R.string.online_search_hint),
    TAG("tag", R.string.online_mode_tag, R.string.online_hint_tag),
    TAGW("tagw", R.string.online_mode_tagw, R.string.online_hint_tagw),
    CIRCLE("circle", R.string.online_mode_circle, R.string.online_hint_circle),
    VA("va", R.string.online_mode_va, R.string.online_hint_va),
    ;

    /**
     * 把输入框原文转成真正发给接口的关键词。
     *
     * - 空输入 → 空串（调用方据此回到作品流，而不是搜一个空标签）；
     * - [KEYWORD] 模式下**原样返回**：用户手打 `$tag:后宫$` 时也能用，等于留了个逃生口；
     * - 其余模式逐词包 `$前缀:词$`；已经带 `$…$` 的词不再包第二层（防止粘贴整串时变成
     *   `$tag:$tag:x$$`）。
     */
    fun toQuery(raw: String): String {
        val tokens = raw.trim().split(WHITESPACE).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return ""
        val p = prefix ?: return tokens.joinToString(" ")
        return tokens.joinToString(" ") { token ->
            if (token.startsWith("$") && token.endsWith("$") && token.length > 2) {
                token
            } else {
                "\$$p:$token\$"
            }
        }
    }

    private companion object {
        /** 半角/全角空格与换行都算分隔（中文输入法常打出全角空格） */
        val WHITESPACE = Regex("[\\s\u3000]+")
    }
}
