package com.localmusic.asmr.data.download

import android.net.Uri
import com.localmusic.asmr.core.error.ErrorCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 下载队列。
 *
 * 用假的 [RemoteFileSource] 与 [FileSink]，不碰 HTTP、不碰 Android：
 * 真机验的是"能不能下"，这里验的是**状态机**——入队去重、暂停、取消清目录、完成进待保存。
 */
class DownloadEngineTest {

    private lateinit var root: File
    private val dispatcher = UnconfinedTestDispatcher()

    /** 立刻把内容写好的假源；[failUrls] 里的地址返回失败 */
    private class FakeSource(private val failUrls: Set<String> = emptySet()) : RemoteFileSource {
        var calls = 0
        override suspend fun fetch(
            url: String,
            target: File,
            expectedSize: Long,
            onProgress: (Long) -> Unit,
        ): FetchResult {
            calls++
            if (url in failUrls) return FetchResult.Failed(ErrorCode.NETWORK)
            target.parentFile?.mkdirs()
            val size = expectedSize.coerceAtLeast(1L)
            target.writeBytes(ByteArray(size.toInt()) { 7 })
            onProgress(size)
            return FetchResult.Success
        }
    }

    /** 卡在 `gate` 上不返回的假源：用来验证"暂停后不再起新文件" */
    private class GatedSource(private val gate: CompletableDeferred<Unit>) : RemoteFileSource {
        val started = mutableListOf<String>()
        override suspend fun fetch(
            url: String,
            target: File,
            expectedSize: Long,
            onProgress: (Long) -> Unit,
        ): FetchResult {
            started += url
            gate.await()
            // 真实的 FileFetcher 每次 IO 都会回到 withContext 检查取消；假源也要有这个检查，
            // 否则"暂停后 gate 放行"会让被取消的协程继续跑完，测出来的结论是假的
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            target.parentFile?.mkdirs()
            target.writeBytes(ByteArray(expectedSize.toInt().coerceAtLeast(1)) { 7 })
            onProgress(expectedSize)
            return FetchResult.Success
        }
    }

    private class FakeSink : FileSink {
        override suspend fun copy(from: File, to: Uri): Result<Long> = Result.success(from.length())
    }

    private fun plan(id: String, sizes: List<Long> = listOf(4, 6)) = DownloadPlan.from(
        tracks = sizes.mapIndexed { index, size ->
            com.localmusic.asmr.data.remote.FlatTrack(
                title = "0$index.mp3",
                hash = "1/$index",
                kind = com.localmusic.asmr.data.remote.TrackKind.AUDIO,
                folderPath = "mp3",
                durationMs = 0,
                size = size,
                streamUrl = null,
                lowQualityUrl = null,
                downloadUrl = "https://cdn/$id/$index.mp3",
            )
        },
        includePrimary = { true },
        // taskId 是 {workId}_{group}：这里用 id 当 workId，测试里才能按 "3_MP3" 这种形式查
        workId = id.toLongOrNull() ?: 1L,
        sourceId = "RJ$id",
        title = "标题",
        groupKey = "MP3",
        coverUrl = null,
        resolveUrl = { it.downloadUrl },
    )

    private fun engine(source: RemoteFileSource = FakeSource()) = DownloadEngine(
        fetcher = source,
        packer = ZipPacker(dispatcher),
        saver = FakeSink(),
        baseDir = root,
        dispatcher = dispatcher,
        clock = { 0L },
    )

    @Before
    fun setUp() {
        root = Files.createTempDirectory("s7-engine").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun 跑完一个任务进待保存并产出zip() = runTest {
        val engine = engine()
        assertTrue(engine.enqueue(plan("1")))

        val task = engine.find("1_MP3")
        assertEquals(DownloadState.PENDING_SAVE, task?.state)
        assertTrue("zip 必须已经生成", File(root, "1_MP3.zip").exists())
        assertEquals(2, task?.filesDone)
    }

    /** 同作品同格式重复点：不能建第二个任务，否则两个 worker 会互相覆盖对方的临时目录 */
    @Test
    fun 重复入队被拒绝() = runTest {
        val engine = engine()
        assertTrue(engine.enqueue(plan("2")))
        // 已完成的任务允许再下一次（换了格式组时 taskId 不同，这里模拟手动重下）
        assertFalse(engine.enqueue(plan("2")))
    }

    @Test
    fun 取消会删掉任务与临时目录() = runTest {
        val engine = engine()
        engine.enqueue(plan("3"))
        assertTrue(File(root, "3_MP3").exists())

        engine.cancel("3_MP3")

        assertNull(engine.find("3_MP3"))
        assertTrue(engine.tasks.value.none { it.id == "3_MP3" })
        assertFalse("源目录要一起删掉，否则下次续传会用到半成品", File(root, "3_MP3").exists())
        assertFalse("zip 也不该留下", File(root, "3_MP3.zip").exists())
    }

    @Test
    fun 下载失败时状态是FAILED并带错误码() = runTest {
        val engine = engine(FakeSource(failUrls = setOf("https://cdn/4/0.mp3")))
        engine.enqueue(plan("4"))

        val task = engine.find("4_MP3")
        assertEquals(DownloadState.FAILED, task?.state)
        assertEquals(ErrorCode.NETWORK, task?.error)
    }

    /** 接口没给体积时不报百分比，界面改显示「n/m 个文件」 */
    @Test
    fun 体积未知时不报百分比() = runTest {
        val engine = engine()
        engine.enqueue(plan("5", sizes = listOf(0, 0)))

        val task = engine.find("5_MP3")
        assertNull(task?.percent)
        assertEquals(2, task?.filesDone)
    }

    /**
     * P0 回归：`availableBytes()` 曾经直接返回 `baseDir.usableSpace`，而 `filesDir/downloads`
     * 从没被创建过 —— `File.usableSpace` 对不存在的路径返回 **0**，
     * 于是第一次点下载就被"空间不足"挡住。这里用一个**不存在**的目录建引擎。
     */
    @Test
    fun 目录不存在时也能算出可用空间() = runTest {
        val missing = File(root, "not-yet-created/downloads")
        val engine = DownloadEngine(FakeSource(), ZipPacker(dispatcher), FakeSink(), missing, dispatcher) { 0L }

        assertTrue("必须先 mkdirs 再取 usableSpace", engine.availableBytes() > 0L)
        assertTrue(missing.exists())
    }

    /** 续传不重下已完成的文件：预置两条成品，只补剩下两条 */
    @Test
    fun 续传只补没下完的文件() = runTest {
        val source = FakeSource()
        val engine = engine(source)
        val dir = File(root, "7_MP3/mp3").apply { mkdirs() }
        File(dir, "00.mp3").writeBytes(ByteArray(4))
        File(dir, "01.mp3").writeBytes(ByteArray(6))

        engine.enqueue(plan("7", sizes = listOf(4, 6, 4, 6)))

        assertEquals(4, engine.find("7_MP3")?.filesDone)
        assertEquals("只该下 02/03 两个文件", 2, source.calls)
    }

    /** 暂停必须真的停下来：已经起的两个连接被取消，后面两个不能再开工 */
    @Test
    fun 暂停后不再起新文件() = runTest {
        val gate = CompletableDeferred<Unit>()
        val source = GatedSource(gate)
        // 与 runTest 共用同一个 scheduler：否则 advanceUntilIdle 推进不了引擎那条协程的取消
        val shared = UnconfinedTestDispatcher(testScheduler)
        val engine = DownloadEngine(source, ZipPacker(shared), FakeSink(), root, shared) { 0L }

        engine.enqueue(plan("8", sizes = listOf(4, 4, 4, 4)))
        assertEquals(DownloadState.DOWNLOADING, engine.find("8_MP3")?.state)
        assertEquals("并发上限是 2", 2, source.started.size)
        assertTrue("入队后应该有 job", engine.hasRunningJob("8_MP3"))

        engine.pause("8_MP3")
        assertFalse("暂停必须真的取消 job", engine.hasRunningJob("8_MP3"))
        // 取消是"投递"到调度器的：不推进队列的话，下面 gate 放行会先于取消生效，
        // 测出来的"还能起新文件"是假象
        advanceUntilIdle()
        assertEquals(DownloadState.PAUSED, engine.find("8_MP3")?.state)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("暂停后不许再起新文件", 2, source.started.size)
    }

    /** 保存请求走队列：任务一多，宿主按顺序弹，不会互相盖掉 */
    @Test
    fun 保存请求排队且按顺序处理() = runTest {
        val engine = engine()
        engine.enqueue(plan("9"))
        engine.enqueue(plan("10"))

        assertEquals(listOf("9_MP3", "10_MP3"), engine.saveQueue.value)

        engine.saveCancelled("9_MP3")
        assertEquals("取消只出队，不能自动重加（否则会无限弹框）", listOf("10_MP3"), engine.saveQueue.value)
        assertEquals(DownloadState.PENDING_SAVE, engine.find("9_MP3")?.state)

        engine.requestSave("9_MP3")
        assertEquals(listOf("10_MP3", "9_MP3"), engine.saveQueue.value)
    }

    /** 孤儿清理：进程被杀后留下的旧目录，超过一天才删 */
    @Test
    fun 清理孤儿目录只删过期的() = runTest {
        val engine = engine()
        val now = 10_000_000_000L
        val old = File(root, "111_MP3").apply { mkdirs() }
        val fresh = File(root, "222_MP3").apply { mkdirs() }
        old.setLastModified(now - 2L * 24 * 60 * 60 * 1000)
        fresh.setLastModified(now)

        engine.cleanupOrphans(now)

        assertFalse("超过一天没动过的要删", old.exists())
        assertTrue("刚留下的可能还要续传，不能删", fresh.exists())
    }

    /**
     * 进度只增不减（2026-11-04 用户反馈"进度条偶尔缩短然后又恢复"）。
     *
     * 假源故意报一串"先大后小"的值，模拟服务器不认 Range 时的归零重下：
     * 界面上可以接受"停住不动"，但不能往回缩。
     */
    @Test
    fun 进度只增不减() = runTest {
        var now = 0L
        lateinit var engine: DownloadEngine
        val observed = mutableListOf<Long>()
        val source = object : RemoteFileSource {
            override suspend fun fetch(
                url: String,
                target: File,
                expectedSize: Long,
                onProgress: (Long) -> Unit,
            ): FetchResult {
                target.parentFile?.mkdirs()
                listOf(6L, 2L, 9L, 10L).forEach { value ->
                    // 节流是 200ms：不动时钟的话中间几次上报会被吞掉
                    now += 300
                    onProgress(value)
                    observed += engine.find("11_MP3")?.bytesDone ?: -1L
                }
                target.writeBytes(ByteArray(10) { 7 })
                return FetchResult.Success
            }
        }
        engine = DownloadEngine(source, ZipPacker(dispatcher), FakeSink(), root, dispatcher) { now }

        engine.enqueue(plan("11", sizes = listOf(10)))

        assertEquals("报 2 的那次不许把总量拉回去", listOf(6L, 6L, 9L, 10L), observed)
        assertEquals("最终必须走到满", 10L, engine.find("11_MP3")?.bytesDone)
    }

    /**
     * 续传时**不许重复计数**。
     *
     * 老实现把"开头就下完的文件"算了两遍（初始 `bytesDone` 加一次、`progressSum` 里又加一次），
     * 续传任务一上来就顶到 100%，`bytesDone` 还会超过 `bytesTotal`。
     */
    @Test
    fun 续传不重复计数() = runTest {
        val engine = engine()
        val dir = File(root, "12_MP3/mp3").apply { mkdirs() }
        File(dir, "00.mp3").writeBytes(ByteArray(4))   // 已下完 4 字节

        engine.enqueue(plan("12", sizes = listOf(4, 6)))

        val task = engine.find("12_MP3")
        assertEquals("总量是 4+6，不能算成 4+4+6", 10L, task?.bytesDone)
        assertEquals(100, task?.percent)
    }

    @Test
    fun 空清单不入队() = runTest {
        val engine = engine()
        val empty = plan("6", sizes = emptyList())
        assertFalse(engine.enqueue(empty))
        assertTrue(engine.tasks.value.isEmpty())
    }
}
