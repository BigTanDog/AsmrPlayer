package com.localmusic.asmr.feature.detail

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归守门（R3 反馈 #1）：在线详情页「图片」chip 里的缩略图不能直接拿 `streamUrl` 当 model。
 *
 * 原缺陷：`TrackTree.flatten` 的 `streamUrl` 来自 `node.mediaStreamUrl`，实测**只有音频节点有值**；
 * 图片节点这里是 null，于是三列网格里全是空白灰块（真机 c10 截图）。修法是退回三级候选链
 * （`viewModel.fileUrl(image)` → `resolver.candidates(track)`，图片同样能按 hash 拼
 * `api/media/stream`）。
 *
 * 为什么读源码：本项目只有 JVM 单测，没有 robolectric / compose ui-test（同 [TouchGuardTest] 的思路），
 * 起不了 Compose 渲染；这里守的是「网格的 model 走 fileUrl」这条规则，把调用换回
 * `image.streamUrl` 用例立刻红。真机证据见 `docs/plans/2026-11-01-R3`。
 */
class DetailImageModelTest {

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
    fun imageGridUsesFileUrl() {
        val text = source("feature/detail/DetailScreen.kt")
        assertTrue(
            "图片网格必须用 viewModel.fileUrl(image)：图片节点的 streamUrl 恒为 null，会让格子变空白",
            text.contains("viewModel.fileUrl(image)"),
        )
    }

    @Test
    fun imageGridDoesNotUseRawStreamUrl() {
        val text = source("feature/detail/DetailScreen.kt")
        assertFalse(
            "不要直接 model = image.streamUrl：这是 R3 图片空白灰块的成因",
            Regex("""model\s*=\s*image\.streamUrl""").containsMatchIn(text),
        )
    }
}
