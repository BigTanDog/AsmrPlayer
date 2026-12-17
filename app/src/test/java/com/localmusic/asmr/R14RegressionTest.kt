package com.localmusic.asmr

import com.localmusic.asmr.data.settings.SettingsStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R14 的守门测试（2026-11-09 用户要求）。
 *
 * 这一轮的缺陷是「页面上看不见的状态」：本地页读哪个根由内存变量决定，
 * 设置页又没有入口。单测能守的是四条链：
 *
 * 1. **默认值**：活动根必须有持久化键，且默认内部存储；
 * 2. **读写闭环**：本地页订阅它，切换时必须落盘；
 * 3. **设置页可见**：音乐库标题右侧要有当前读取路径，当前目录行前要有金点；
 * 4. **添加即选中**：第一次授权 SD 后自动切过去，否则用户还是觉得"加了读不到"。
 */
class R14RegressionTest {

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
    fun activeRootHasInternalDefault() {
        assertEquals("internal", SettingsStore.LOCAL_ROOT_INTERNAL)
        assertEquals("sd", SettingsStore.LOCAL_ROOT_SD)

        val settings = source("data/settings/SettingsStore.kt")
        assertTrue("活动根必须有持久化键 saf_active_root", settings.contains("saf_active_root"))
        assertTrue(
            "默认值必须是内部存储，不能是 SD",
            settings.contains("else LOCAL_ROOT_INTERNAL"),
        )
        assertTrue("必须有写入活动根的方法", settings.contains("setActiveLocalRoot"))
    }

    @Test
    fun localPageSubscribesAndPersistsSelection() {
        val local = source("feature/local/LocalViewModel.kt")
        assertTrue("本地页必须订阅活动根", local.contains("settings.activeLocalRoot"))
        assertTrue("切换根时必须落盘", local.contains("settings.setActiveLocalRoot"))
        assertTrue(
            "回落逻辑必须同时看两个根是否可用",
            local.contains("internalAvailable") && local.contains("sdAvailable"),
        )
    }

    @Test
    fun settingsPageShowsCurrentPathAndGoldDot() {
        val screen = source("feature/settings/SettingsScreen.kt")
        assertTrue("设置页必须挂上音乐库分组", screen.contains("LibrarySection("))

        val library = source("feature/settings/LibrarySection.kt")
        assertTrue(
            "音乐库标题右侧必须显示当前读取路径",
            library.contains("R.string.settings_library_active"),
        )
        assertTrue("目录行必须能切换活动根", library.contains("onSwitchRoot"))
        assertTrue(
            "金点要标在当前目录行上",
            library.contains("active = internalActive") && library.contains("active = sdActive"),
        )

        val rows = source("feature/settings/SettingsRows.kt")
        val theme = source("ui/theme/Theme.kt")
        assertTrue(
            "琥珀色只能有一个出处：Theme.GOLD = #C6A275",
            theme.contains("GOLD = Color(0xFFC6A275)"),
        )
        assertTrue("金点必须引用语义色 GOLD，不能自己写十六进制", rows.contains("isActive) GOLD else"))
        assertTrue("金点必须是圆点", rows.contains("CircleShape"))
    }

    @Test
    fun addingSdSelectsIt() {
        val vm = source("feature/settings/SettingsViewModel.kt")
        val setSd = vm.substringAfter("fun setSdRoot").substringBefore("fun setActiveRoot")
        assertTrue(
            "第一次授权 SD 后要自动切到 SD，否则用户会以为加了读不到",
            setSd.contains("setActiveLocalRoot(SettingsStore.LOCAL_ROOT_SD)"),
        )
    }

    @Test
    fun switchHintAndLabelsExist() {
        val strings = res("values/strings.xml")
        listOf(
            "settings_library_active",
            "settings_library_active_slot",
            "settings_library_switch_hint",
            "settings_active_internal",
            "settings_active_sd",
        ).forEach { key ->
            assertTrue("strings.xml 缺少 $key", strings.contains("name=\"$key\""))
        }
        assertFalse(
            "切换提示不能写成无意义的占位文案",
            strings.contains("name=\"settings_library_switch_hint\">切换</string>"),
        )
    }
}
