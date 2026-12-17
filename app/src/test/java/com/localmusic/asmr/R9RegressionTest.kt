package com.localmusic.asmr

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R9 的守门测试：详情页的「当前播放」**必须从播放器派生**，不许再存副本。
 *
 * 工程没有 Compose UI 测试（`AGENTS.md §5`），而这条 bug 的根因是"状态从哪儿来"——
 * VM 里那份副本**永远没人回写**，任何纯函数都测不出"没人调它"。所以按
 * [R8RegressionTest] 的办法守源码规则：谁再往详情页塞一份 hash 副本，这里就红。
 */
class R9RegressionTest {

    private fun source(relative: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    @Test
    fun detailPlayingStateComesFromPlayer() {
        val vm = source("feature/detail/DetailViewModel.kt")
        assertFalse(
            "DetailViewModel 不能再存 playingHash：UI 自建播放态副本必然与播放器分叉（TDD §11.7）",
            vm.contains("playingHash"),
        )
        assertFalse(
            "不能再有 markPlaying 这种「点播即写死」的入口",
            vm.contains("markPlaying"),
        )

        val screen = source("feature/detail/DetailScreen.kt")
        assertTrue("详情页必须收播放器当前的 mediaId", screen.contains("playingMediaId: String?"))
        assertTrue(
            "当前行判据必须走 PlaybackIds.isCurrentRemote(playingMediaId, …)",
            screen.contains("PlaybackIds.isCurrentRemote(playingMediaId"),
        )
    }

    @Test
    fun shellPassesPlayerMediaIdToDetail() {
        val shell = source("ui/ShellScreen.kt")
        // 只看 DetailScreen(...) 这一段：LocalScreen 早就传了同一句，
        // 整文件搜会把"本地列表传了"误当成"详情页也传了"
        val detailCall = shell.substringAfter("DetailScreen(").substringBefore("if (showPlayer)")
        assertTrue(
            "ShellScreen 必须把 playerState.mediaId 传给详情页",
            detailCall.contains("playingMediaId = playerState.mediaId.takeIf { playerState.hasQueue }"),
        )
        assertFalse("点播后不许再往详情页写一份 hash", shell.contains("detailViewModel.markPlaying"))
    }

    @Test
    fun remoteMediaIdHasOneSource() {
        // 契约单源：拼法只许在 PlaybackIds 里写一次，别处再写 asmr: 字面量迟早又会分叉
        assertTrue(
            "MediaItemFactory 的在线 mediaId 要走 PlaybackIds.remote",
            source("playback/MediaItemFactory.kt").contains("PlaybackIds.remote(hash)"),
        )
        val detailVm = source("feature/detail/DetailViewModel.kt")
        assertFalse(
            "DetailViewModel 里不许再出现 asmr: 字面量",
            detailVm.contains("\"asmr:\$"),
        )
    }
}
