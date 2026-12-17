package com.localmusic.asmr.data.auth

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 账号与本地进度必须零依赖（PRD FR-A10 / FR-A12）。
 *
 * 原风险：登录/登出/换号时顺手"刷新一下进度"，或者失效降级时清空缓存目录，
 * 结果是「退出登录把听到一半的进度弄没了」——这类 bug 单测很难从行为上抓到，
 * 所以直接守源码：账号相关的包**不许出现 `ProgressStore`**。
 *
 * 另外守一条安全底线：`data/auth` 里不许出现 `Log.`。
 * token / 密文 / 密码任何一个落到 logcat 都是凭据泄漏，宁可这层不打日志。
 */
class AccountIsolationTest {

    private fun sourceDir(relative: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码目录 src/main/java/com/localmusic/asmr/$relative")
    }

    /**
     * 只看**代码**，先剥掉注释。
     *
     * 第一版没剥，结果被自己的文档注释绊倒：`AuthStore.logout()` 上写着
     * 「**不碰 `ProgressStore`**（PRD FR-A12）」，测试把它当成了违规。
     * 守门测试要拦的是"用了什么"，不是"提到了什么"。
     */
    private fun codeOf(text: String): String = text
        .replace(Regex("""/\*[\s\S]*?\*/"""), "")
        .replace(Regex("""//[^\n]*"""), "")

    private fun texts(relative: String): List<Pair<String, String>> =
        sourceDir(relative).walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.name to codeOf(it.readText()) }
            .toList()

    @Test
    fun accountCodeNeverTouchesProgressStore() {
        val packages = listOf("data/auth", "feature/account", "feature/personal")
        packages.forEach { pkg ->
            val files = texts(pkg)
            assertTrue("$pkg 下应该有源码，路径检查本身失效了", files.isNotEmpty())
            files.forEach { (name, text) ->
                assertFalse(
                    "$pkg/$name 碰了 ProgressStore：登录/登出/失效降级都不该影响本机播放进度",
                    text.contains("ProgressStore") || text.contains("progressStore"),
                )
            }
        }
    }

    @Test
    fun authCodeNeverLogs() {
        texts("data/auth").forEach { (name, text) ->
            assertFalse(
                "data/auth/$name 出现 Log.：token、密文、密码任何一个进 logcat 都是凭据泄漏",
                text.contains("Log."),
            )
        }
    }
}
