package com.localmusic.asmr

import com.localmusic.asmr.data.remote.Mirrors
import com.localmusic.asmr.data.remote.RemoteModule
import com.localmusic.asmr.data.remote.interceptor.MirrorFailoverInterceptor
import java.io.File
import java.io.IOException
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * R23 的守门测试（开源前去掉全部内置线路链接）。
 *
 * 1. 网络层：没有配置线路时必须直接失败且**不把请求发出去**；
 *    配置了线路后占位域名与不重试的写接口都要改写到用户填写的线路，CDN 原样放行。
 * 2. 接线：线路恢复收口到 AppContainer 单一 collector；在线页无线路显示空态且不请求；
 *    弹窗只在绑定过默认线路后才显示「恢复默认线路」；设置页空值显示「请输入线路」。
 * 3. 文案：不提供任何具体线路链接写进作者说 / 免责声明 / 输入提示。
 */
class R23RegressionTest {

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

    private class FakeChain(private val request: Request) : Interceptor.Chain {
        val proceeded = mutableListOf<Request>()

        override fun request(): Request = request

        override fun proceed(request: Request): Response {
            proceeded += request
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("".toResponseBody())
                .build()
        }

        override fun connection(): Connection? = null
        override fun call(): Call = throw UnsupportedOperationException()
        override fun connectTimeoutMillis(): Int = 0
        override fun readTimeoutMillis(): Int = 0
        override fun writeTimeoutMillis(): Int = 0
        override fun withConnectTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit): Interceptor.Chain = this
        override fun withReadTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit): Interceptor.Chain = this
        override fun withWriteTimeout(timeout: Int, unit: java.util.concurrent.TimeUnit): Interceptor.Chain = this
    }

    private fun placeholderUrl(path: String) = "https://${Mirrors.PLACEHOLDER_HOST}$path"

    @Test
    fun noLineFailsWithoutSendingAnyRequest() {
        val router = RemoteModule().router
        val chain = FakeChain(Request.Builder().url(placeholderUrl("/api/works")).build())
        try {
            MirrorFailoverInterceptor(router).intercept(chain)
            fail("没有配置线路时必须直接抛 IOException")
        } catch (e: IOException) {
            // expected
        }
        assertTrue("不能把请求发到占位域名或任何内置域名上", chain.proceeded.isEmpty())
    }

    @Test
    fun defaultModuleHasNoBuiltInLines() {
        val module = RemoteModule()
        assertTrue("未配置时没有任何候选线路", module.router.order().isEmpty())
        assertEquals("", module.router.currentHost.value)
        assertFalse("还没恢复过线路", module.lineReady.value)
    }

    @Test
    fun applyOverrideRewritesPlaceholderToUserLine() {
        val module = RemoteModule()
        module.applyOverride("line.example.com")
        assertTrue(module.lineReady.value)
        assertEquals("line.example.com", module.router.currentHost.value)

        val chain = FakeChain(Request.Builder().url(placeholderUrl("/api/works")).build())
        MirrorFailoverInterceptor(module.router).intercept(chain)
        val sent = chain.proceeded.single()
        assertEquals("line.example.com", sent.url.host)
        assertEquals("https", sent.url.scheme)
    }

    @Test
    fun nonRetryableWriteStillRewritesToUserLineOnce() {
        val module = RemoteModule()
        module.applyOverride("line.example.com")
        val chain = FakeChain(
            Request.Builder().url(placeholderUrl("/api/review")).post("".toRequestBody()).build()
        )
        MirrorFailoverInterceptor(module.router).intercept(chain)
        val sent = chain.proceeded.single()
        assertEquals("line.example.com", sent.url.host)
    }

    @Test
    fun cdnIsPassedThroughUntouched() {
        val module = RemoteModule()
        module.applyOverride("line.example.com")
        val chain = FakeChain(
            Request.Builder().url("https://raw.kiko-play-niptan.one/media/stream/1/2.mp3").build()
        )
        MirrorFailoverInterceptor(module.router).intercept(chain)
        assertEquals("raw.kiko-play-niptan.one", chain.proceeded.single().url.host)
    }

    @Test
    fun applyOverrideRejectsInvalidLine() {
        val module = RemoteModule()
        module.applyOverride("line.example.com")
        module.applyOverride("ht tp://bad")
        assertEquals("", module.router.currentHost.value)
        assertTrue("非法值等于没有配置线路", module.router.order().isEmpty())
        assertTrue("恢复流程已结束，UI 应进入未配置态", module.lineReady.value)
    }

    @Test
    fun mainSourceHasNoBuiltInLineDomains() {
        listOf(
            "data/remote/Mirrors.kt",
            "data/remote/RemoteModule.kt",
            "data/remote/MirrorRouter.kt",
            "di/AppContainer.kt",
        ).forEach { file ->
            val text = source(file)
            listOf("api.asmr-100.com", "api.asmr-200.com", "api.asmr-300.com").forEach { host ->
                assertFalse("$file 不应再内置具体线路 $host", text.contains(host))
            }
            assertFalse("$file 不应再写死 api.asmr.one", text.contains("api.asmr.one"))
        }
        assertTrue(
            "内置线路池必须为空",
            source("data/remote/RemoteModule.kt").contains("MirrorRouter(emptyList())"),
        )
    }

    @Test
    fun lineIsRestoredOnColdStartFromSingleWriter() {
        val container = source("di/AppContainer.kt")
        assertTrue("AppContainer 必须冷启动就恢复线路", container.contains("settings.mirrorOverride.collect"))
        assertTrue("旧版本已保存的线路要补登记为默认线路", container.contains("ensureMirrorDefault(line)"))
        assertFalse(
            "在线页不能再自己写 router（双写）",
            source("feature/online/OnlineViewModel.kt").contains("applyOverride"),
        )
        assertFalse(
            "设置页不再直接写 router（统一走 collector）",
            source("feature/settings/SettingsViewModel.kt").contains("applyOverride"),
        )
    }

    @Test
    fun onlinePageShowsNoLineStateWithoutRequesting() {
        val vm = source("feature/online/OnlineViewModel.kt")
        assertTrue("无线路要进入 noLine 状态", vm.contains("noLine = true"))
        assertTrue("刷新入口在无线路时不发请求", vm.contains("if (_state.value.noLine)"))
        assertTrue("翻页入口在无线路时不发请求", vm.contains("if (current.noLine) return"))
        assertTrue("无线路空态要有独立分支", source("feature/online/OnlineScreen.kt").contains("state.noLine"))
        assertTrue(source("feature/online/OnlineScreen.kt").contains("R.string.online_no_line"))
    }

    @Test
    fun restoreDefaultOnlyShownAfterFirstValidLine() {
        val dialog = source("ui/common/MirrorDialog.kt")
        assertTrue("恢复默认线路按钮要按是否已绑定默认线路显示", dialog.contains("if (canRestoreDefault)"))
        assertTrue(dialog.contains("onRestoreDefault"))

        val screen = source("feature/settings/SettingsScreen.kt")
        assertTrue(screen.contains("canRestoreDefault = !state.mirrorDefault.isNullOrBlank()"))
        assertTrue("无线路时设置行显示「请输入线路」", screen.contains("R.string.online_line_unset"))

        val store = source("data/settings/SettingsStore.kt")
        assertTrue("第一次保存要原子绑定默认线路", store.contains("saveMirrorLine"))
        assertTrue(store.contains("if (prefs[Keys.MIRROR_DEFAULT].isNullOrBlank())"))
        assertTrue("恢复默认线路回到默认值", store.contains("restoreDefaultMirrorLine"))
    }

    @Test
    fun textsSayNoLineLinksProvided() {
        val strings = res("values/strings.xml")
        val about = res("values/strings_about.xml")
        val all = strings + about
        assertTrue(strings.contains("请先到右上角设置 → 线路填写线路"))
        assertTrue(strings.contains("恢复默认线路"))
        assertTrue(strings.contains("请输入线路"))
        assertTrue("线路输入提示不能带具体域名", !strings.substringAfter("name=\"online_line_hint\"").substringBefore("</string>").contains("asmr"))
        assertTrue("作者说要写明不提供具体线路链接", about.contains("不提供任何具体线路链接"))
        assertTrue("免责声明要写明不提供具体线路链接", about.contains("不内置、不提供任何具体线路链接"))
    }
}
