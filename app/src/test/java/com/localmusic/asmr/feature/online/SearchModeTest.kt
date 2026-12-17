package com.localmusic.asmr.feature.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 在线搜索模式（R20）：输入原文 → 发给接口的关键词。
 *
 * 语法是 asmr.one 自己的（`$tag:后宫$` 这类），2026-11-21 用真接口核过命中数：
 * `$tag:后宫$` 1219 / 裸词 1293 / `$tagw:后宫$` 1599 / `$circle:DLsite$` 44（裸词 62978）。
 *
 * 这里守的是"包前缀"这一层：**输入框只显示用户打的字**，前缀只在发请求时加；
 * 包里多一层或少一层都会让搜索结果变成 0（或者变成模糊搜索，看起来像功能没生效）。
 */
class SearchModeTest {

    private val dollar = '$'

    @Test
    fun `关键词模式原样透传`() {
        assertEquals("后宫", SearchMode.KEYWORD.toQuery("后宫"))
        // 用户自己写整串语法时也能用（等于留了个逃生口）
        assertEquals("${dollar}tag:后宫$dollar", SearchMode.KEYWORD.toQuery("${dollar}tag:后宫$dollar"))
    }

    @Test
    fun `四个模式各自包对前缀`() {
        assertEquals("${dollar}tag:后宫$dollar", SearchMode.TAG.toQuery("后宫"))
        assertEquals("${dollar}tagw:后宫$dollar", SearchMode.TAGW.toQuery("后宫"))
        assertEquals("${dollar}circle:DLsite$dollar", SearchMode.CIRCLE.toQuery("DLsite"))
        assertEquals("${dollar}va:伊ヶ崎綾香$dollar", SearchMode.VA.toQuery("伊ヶ崎綾香"))
    }

    @Test
    fun `多关键词按空白切词逐词包前缀`() {
        // 用户备选需求：后宫 + 空格 + 女仆 → 接口按"与"处理（实测 85 条）
        assertEquals(
            "${dollar}tag:后宫$dollar ${dollar}tag:女仆$dollar",
            SearchMode.TAG.toQuery("后宫 女仆"),
        )
        // 全角空格、多个空格、首尾空白都要吃掉，否则会拼出 "$tag:后宫$  " 这种
        assertEquals(
            "${dollar}tag:后宫$dollar ${dollar}tag:女仆$dollar",
            SearchMode.TAG.toQuery("  后宫\u3000 女仆  "),
        )
        // 关键词模式多个词原样带空格（接口自己按空格分词）
        assertEquals("后宫 女仆", SearchMode.KEYWORD.toQuery(" 后宫  女仆 "))
    }

    @Test
    fun `空输入不产生查询`() {
        SearchMode.entries.forEach { mode ->
            assertEquals("${mode.name} 空输入要回到作品流", "", mode.toQuery(""))
            assertEquals("${mode.name} 纯空白同理", "", mode.toQuery("   \u3000 "))
        }
    }

    @Test
    fun `已经是整串语法的词不再包第二层`() {
        // 粘贴网页上的 $tag:后宫$ 时，不能变成 $tag:$tag:后宫$$
        assertEquals(
            "${dollar}tag:后宫$dollar",
            SearchMode.TAG.toQuery("${dollar}tag:后宫$dollar"),
        )
    }

    @Test
    fun `五个模式的文案与占位都有对应资源`() {
        // 只是防"加了枚举忘了加文案"：资源 id 不能是 0
        SearchMode.entries.forEach { mode ->
            assertNotEquals("${mode.name} 缺 label", 0, mode.labelRes)
            assertNotEquals("${mode.name} 缺 hint", 0, mode.hintRes)
        }
    }
}
