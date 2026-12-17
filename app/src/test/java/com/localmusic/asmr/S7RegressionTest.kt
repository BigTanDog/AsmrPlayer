package com.localmusic.asmr

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S7 的源码守门。
 *
 * 这些规则**没有纯函数可以测**（都是"某处有没有那句代码"），但它们一断就会退回原缺陷：
 * 图片格子点不开、本地图片行不可点、取消下不动、限流又盖住媒体流。
 * 与 `R8RegressionTest` / `R9RegressionTest` 同一套做法。
 */
class S7RegressionTest {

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
    fun 音轨必须透传下载地址() {
        val tree = source("data/remote/TrackTree.kt")
        assertTrue("FlatTrack 必须有 downloadUrl 字段", tree.contains("val downloadUrl: String?"))
        assertTrue(
            "flatten 必须把 mediaDownloadUrl 传下去，否则下载只能退回流地址",
            tree.contains("downloadUrl = node.mediaDownloadUrl"),
        )
    }

    /** 媒体流在限流队列里时，点开一张图要等 500ms 起步，下载也被拖慢（S7 计划 §5.1） */
    @Test
    fun 媒体流必须放行限流() {
        val mirrors = source("data/remote/Mirrors.kt")
        assertTrue(
            "isMediaPath 必须包含 /api/media/stream/",
            mirrors.contains("/api/media/stream/"),
        )
    }

    @Test
    fun 详情页图片格子必须可点() {
        val screen = source("feature/detail/DetailScreen.kt")
        assertTrue("详情页必须收 onOpenImage", screen.contains("onOpenImage: (List<ImageRef>, Int) -> Unit"))
        assertTrue("图片格子必须有 clickable", Regex("""aspectRatio\(1f\)[\s\S]{0,400}clickable""").containsMatchIn(screen))
    }

    @Test
    fun 本地图片行必须可点() {
        val screen = source("feature/local/LocalScreen.kt")
        assertTrue(
            "MediaKind.IMAGE 必须进 clickable 判定，否则长按/点击都没反应",
            Regex("""val clickable =[\s\S]{0,200}MediaKind\.IMAGE""").containsMatchIn(screen),
        )
        assertTrue("必须把整批图片交出去", screen.contains("onOpenImage: (List<ImageRef>, Int) -> Unit"))
    }

    /**
     * 取文件必须可被取消。
     *
     * 实现用的是**阻塞 `execute()` + `invokeOnCompletion` 里 `call.cancel()`**，
     * 不是 `suspendCancellableCoroutine + enqueue`：两者都能真正打断 socket，
     * 而前者不需要把回调式 API 再包一层。**这条断言守的是"有 cancel 兜底"**，
     * 不是"必须用 enqueue"——0.7.0 的文档曾写成 enqueue，已按实现订正（S7 计划 §17）。
     */
    @Test
    fun 取文件必须可被取消() {
        val fetcher = source("data/download/FileFetcher.kt")
        assertTrue("必须注册取消时打断连接的兜底", fetcher.contains("invokeOnCompletion"))
        assertTrue("必须真的 call.cancel()", fetcher.contains("call.cancel()"))
    }

    /** `availableBytes()` 不 mkdirs 就会返回 0，第一次点下载被"空间不足"挡住（0.7.0 的真 bug） */
    @Test
    fun 可用空间必须先建目录() {
        val engine = source("data/download/DownloadEngine.kt")
        val block = engine.substringAfter("fun availableBytes()").take(300)
        assertTrue("availableBytes 里必须 mkdirs 后再取 usableSpace", block.contains("mkdirs()"))
    }

    /** 保存宿主必须走队列：按"第一个 PENDING_SAVE"驱动会让第二个任务永远卡住 */
    @Test
    fun 保存宿主必须用队列() {
        val host = source("feature/download/DownloadSaveHost.kt")
        assertTrue("必须观察 saveQueue", host.contains("engine.saveQueue"))
        assertTrue("inFlightId 必须能扛转屏", host.contains("rememberSaveable"))
        assertTrue("成功提示要在 SAVED 之后", host.contains("DownloadState.SAVED"))
    }

    /** 下载页不许直接改 SAVING：宿主看不见请求，任务会永远停在"正在保存" */
    @Test
    fun 下载页不许直接改保存状态() {
        val screen = source("feature/download/DownloadScreen.kt")
        assertFalse("保存按钮必须走 requestSave", screen.contains("engine.markSaving"))
        assertTrue(screen.contains("engine.requestSave"))
    }

    /** 进程被杀后留下的临时目录要有人在启动时清 */
    @Test
    fun 启动要清下载孤儿() {
        val app = source("AsmrApp.kt")
        assertTrue("App 启动必须清下载孤儿目录", app.contains("cleanupOrphans()"))
    }

    @Test
    fun 引擎必须自带作用域() {
        val container = source("di/AppContainer.kt")
        assertTrue("容器要暴露 downloadEngine", container.contains("val downloadEngine"))
        assertTrue("容器要暴露 downloadIndex", container.contains("val downloadIndex"))
        val engine = source("data/download/DownloadEngine.kt")
        assertTrue(
            "引擎必须自己建作用域（容器刻意没有 applicationScope）",
            engine.contains("CoroutineScope(SupervisorJob()"),
        )
    }

    /** 保存框 launcher 挂在下载页里时，"下载完成但页面没开"会直接丢事件 */
    @Test
    fun 保存宿主必须常驻() {
        val shell = source("ui/ShellScreen.kt")
        assertTrue("ShellScreen 必须挂 DownloadSaveHost", shell.contains("DownloadSaveHost("))
        assertTrue("保存成功后要立刻置脏角标", shell.contains("downloadIndex.invalidate()"))
    }
}
