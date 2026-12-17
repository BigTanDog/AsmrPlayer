package com.localmusic.asmr

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R12 的守门测试（2026-11-07 用户要求）。
 *
 * 这一轮几乎全是"文案与入口"，没有任何算法——单测能守的只有三件事：
 *
 * 1. **入口必须在**：设置页最下方的「关于」是三页文案的**唯一**入口，被谁顺手删掉，
 *    用户就再也看不到授权与免责声明（这类"看得见的删除"没有编译错误，只有用户投诉）；
 * 2. **三段文案必须齐全**：长文本在 `strings.xml` 里被误删/误替换时，弹窗会变成空白页；
 * 3. **不许偷偷加"检查更新"**：用户明确要求不做自动检索，这条只能靠源码守
 *    （出现网络客户端引用就说明有人开始写版本接口了）。
 */
class R12RegressionTest {

    private fun source(relative: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    private fun res(relative: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/res/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到资源 src/main/res/$relative")
    }

    @Test
    fun aboutEntryLivesAtBottomOfSettings() {
        val settings = source("feature/settings/SettingsScreen.kt")
        assertTrue("设置页必须挂「关于」入口", settings.contains("R.string.about_entry"))
        assertTrue("点开必须是三选一弹窗", settings.contains("AboutMenuDialog("))
        assertTrue("选项页要能进到具体一页", settings.contains("AboutContentDialog("))
        assertTrue(
            "版本号要以行尾 value 的形式呈现（原来那行孤立小字已并进去）",
            settings.contains("stringResource(R.string.settings_version, versionName)"),
        )

        // 顺序：关于分组排在其余分组之后（"最下方"）
        val aboutIndex = settings.indexOf("R.string.settings_section_about")
        assertTrue("找不到关于分组", aboutIndex > 0)
        listOf(
            "R.string.settings_section_library",
            "R.string.settings_section_playback",
            "R.string.settings_section_online",
            "R.string.settings_section_lyric",
            "R.string.settings_section_background",
        ).forEach { section ->
            assertTrue("关于必须是最后一个分组：$section 跑到它后面去了", settings.indexOf(section) < aboutIndex)
        }
    }

    @Test
    fun aboutHasExactlyThreePages() {
        // 顺序就是弹窗里从上到下的顺序，改动会被这里发现
        assertEquals(
            listOf("AUTHOR", "UPDATE", "DISCLAIMER"),
            com.localmusic.asmr.feature.settings.AboutPage.entries.map { it.name },
        )
    }

    @Test
    fun repoUrlIsHttpAndSingleSourced() {
        val url = com.localmusic.asmr.feature.settings.AboutContent.REPO_URL
        assertTrue("项目主页必须是 https：$url", url.startsWith("https://"))
        assertTrue("项目主页应指向 github：$url", url.contains("github.com/"))

        // 只许出现在 AboutContent 里：散落成第二处字面量就会和 README 慢慢对不上
        val dialogs = source("feature/settings/AboutDialogs.kt")
        assertFalse(
            "弹窗里不许再写一份裸地址，一律走 AboutContent.REPO_URL",
            dialogs.contains("https://github.com/"),
        )
        assertTrue("弹窗必须引用常量", dialogs.contains("AboutContent.REPO_URL"))
    }

    @Test
    fun longTextsArePresent() {
        // R23 起关于页长文案拆到 strings_about.xml（避免 strings.xml 超过 20KB 钩子上限）
        val strings = res("values/strings.xml") + res("values/strings_about.xml")
        // 三段正文 + 三个标题 + 三点说明都在，删一段这里就红
        listOf(
            "about_author_body", "about_disclaimer_body",
            "about_author", "about_update", "about_disclaimer",
            "about_author_desc", "about_update_desc", "about_disclaimer_desc",
            "about_update_no_auto", "about_update_tip", "about_close", "about_no_browser",
        ).forEach { key ->
            assertTrue("strings.xml 缺少 $key", strings.contains("name=\"$key\""))
        }
        // 关键承诺句必须还在（防止被"精简"到失去意义）
        assertTrue(
            "作者说里必须保留「不得商用分发」这句",
            strings.contains("未经作者书面许可，请勿将其（含修改版、衍生版）出售"),
        )
        assertTrue(
            "作者说里必须保留被骗声明",
            strings.contains("如果您是从商家途径花钱买到的本软件"),
        )
        assertTrue(
            "免责声明里必须保留「不提供翻墙/代理」这句",
            strings.contains("它不提供翻墙、代理或绕过地域限制的能力"),
        )
        assertTrue(
            "免责声明里必须保留「按现状提供」",
            strings.contains("不附带任何明示或暗示的担保"),
        )
    }

    @Test
    fun noAutoUpdateCheck() {
        val dialogs = source("feature/settings/AboutDialogs.kt")
        // 只允许「把 URL 丢给系统浏览器」这一种对外动作
        assertTrue("检测更新只用 ACTION_VIEW 打开浏览器", dialogs.contains("Intent.ACTION_VIEW"))
        listOf("OkHttpClient", "Retrofit", "api.", "/api/", "versionCode >= ").forEach { forbidden ->
            assertFalse(
                "用户明确要求不做自动检查更新，这里不该出现 $forbidden",
                dialogs.contains(forbidden),
            )
        }
    }
}
