package com.localmusic.asmr

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R11 的守门测试（2026-11-06 用户两条反馈）。
 *
 * 工程没有 Compose UI 测试、也没有真机网络（`AGENTS.md §5`），
 * 这两条改动又都是"接线"问题——单测能证明解析正确，但证明不了"有人调它"：
 *
 * 1. **重启后在线字幕**：以前字幕只在详情页点播那一瞬间装载，重启后详情页不存在，
 *    于是音频能放、词永远空。守的是「播放器这一层必须自己去补字幕」这条接线，
 *    谁把它删了这里就红（`RemoteLyricsLoaderTest` 只证明算法对，证明不了调用点还在）。
 * 2. **在线页去掉线路行**：守的是「在线页不再渲染线路」，同时
 *    「设置页的线路入口还在」——避免哪天为了省事把功能整个删掉。
 */
class R11RegressionTest {

    private fun source(relative: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    @Test
    fun playbackRestoresOnlineLyrics() {
        val connection = source("playback/PlaybackConnection.kt")
        assertTrue(
            "PlaybackConnection 必须自己补在线字幕：重启后详情页不在，没有第二个调用点会做这件事",
            connection.contains("remoteLyrics.load("),
        )
        assertTrue(
            "syncState 里必须真的去询问（否则队列恢复后没人触发）",
            connection.contains("loadLyricsIfNeeded(c)"),
        )
        assertTrue(
            "换曲要能重新问一次：清空标记",
            connection.contains("lyricsAskedFor = null"),
        )
    }

    @Test
    fun snapshotCarriesWorkId() {
        // 重启后只有 mediaId，没有 workId 就查不了 /api/tracks/{id}
        assertTrue(
            "在线条目必须把 workId 写进 extras",
            source("playback/MediaItemFactory.kt").contains("EXTRA_WORK_ID"),
        )
        val snapshot = source("playback/QueueSnapshotStore.kt")
        assertTrue("快照必须落盘 workId", snapshot.contains("obj.addProperty(\"workId\""))
        assertTrue("快照必须读回 workId", snapshot.contains("longOrZero(\"workId\")"))
        // 只查代码行：文件头的注释里本来就写着"别用 Gson 反射"，注释里出现不算违规
        val code = snapshot.lines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") }
        assertFalse(
            "快照不能改回 Gson 反射（R8 后泛型签名被裁，坑 35）",
            code.any { it.contains("QueueSnapshot::class.java") },
        )
    }

    @Test
    fun detailPageUsesSharedLoader() {
        val vm = source("feature/detail/DetailViewModel.kt")
        assertTrue("详情页也必须走同一个装载器", vm.contains("lyricsLoader.load("))
        assertFalse(
            "字幕配对逻辑不许在详情页再写一份（以前 loadOne 就是第二份）",
            vm.contains("private suspend fun loadOne("),
        )
    }

    @Test
    fun onlinePageHasNoMirrorRow() {
        val screen = source("feature/online/OnlineScreen.kt")
        assertFalse("在线页不再显示线路行（用户 R11 反馈）", screen.contains("online_line_label"))
        assertFalse("在线页不再自带线路对话框", screen.contains("MirrorDialog("))

        val vm = source("feature/online/OnlineViewModel.kt")
        assertFalse("在线页不再用到当前线路", vm.contains("val currentDomain"))
        assertFalse("在线页不再能改线路", vm.contains("fun setMirror("))

        // 功能没被删，只是挪到设置页
        val settings = source("feature/settings/SettingsScreen.kt")
        assertTrue("设置页必须留着线路入口", settings.contains("MirrorDialog("))
        assertTrue(
            "设置页要显示当前线路与未配置提示",
            settings.contains("R.string.online_line_unset"),
        )
    }
}
