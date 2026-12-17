package com.localmusic.asmr.data.download

import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

/** 单文件下载的结果。`Cancelled` 与失败分开，界面才能区分"用户点的"和"真出错了"。 */
sealed interface FetchResult {
    data object Success : FetchResult
    data class Failed(val error: ErrorCode, val cause: Throwable? = null) : FetchResult
    data object Cancelled : FetchResult
}

/** 单文件取回的抽象。为的是让下载引擎能在纯 JVM 单测里换成一个假的源，不必起 HTTP 服务。 */
interface RemoteFileSource {
    suspend fun fetch(
        url: String,
        target: File,
        expectedSize: Long,
        onProgress: (Long) -> Unit = {},
    ): FetchResult
}

/**
 * 唯一一个"发 GET 并写盘"的地方（S7 计划 §5.3）。
 *
 * 两个入口共用它：多文件的 `DownloadEngine`（打包用）与单文件的 `ImageSaver`（长按保存）。
 *
 * 三条必须守住的规则：
 *
 * 1. **必须用 `RemoteModule.okHttpClient`**。否则没有镜像改写、请求头与 Authorization，
 *    直连 API 域在换线路时全废。
 * 2. **取消要真的断连接**。OkHttp 的同步 `execute()` 不理会协程取消：只把 Job 标成 cancelled，
 *    连接还在跑、`.part` 还在长，用户看到的是"点了取消它还在下"。所以这里在 Job 完成时
 *    `call.cancel()` 把 socket 打掉。
 * 3. **写入必须原子**：先写 `.part`，长度校验通过才 rename。中途失败/被杀留下的是 `.part`，
 *    下次进来能接着传，不会出现"文件名对、内容缺半截"的假文件。
 */
class FileFetcher(
    private val client: OkHttpClient,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : RemoteFileSource {

    override suspend fun fetch(
        url: String,
        target: File,
        expectedSize: Long,
        onProgress: (Long) -> Unit,
    ): FetchResult = withContext(io) {
        val part = File(target.parentFile, target.name + PART_SUFFIX)
        target.parentFile?.mkdirs()

        // 已经下完（上次完成但没来得及 rename）：直接收工
        if (expectedSize > 0L && target.length() == expectedSize) return@withContext FetchResult.Success
        if (expectedSize > 0L && part.length() == expectedSize) {
            return@withContext rename(part, target)
        }

        // 起点每轮重算（见循环内注释），声明成 0 只是给它一个类型
        var offset = 0L
        var attempt = 0
        var lastError: ErrorCode? = null

        while (attempt < MAX_ATTEMPTS) {
            attempt++
            // **每次重试都按 `.part` 的当前长度重算起点**。
            // 上一次尝试可能已经写进了一部分字节（网络中断就发生在半路），
            // 还拿旧 offset 发 Range 会让 `FileOutputStream(append = true)` 从 EOF 续写、
            // 文件里出现重复片段：长度校验不过 → 下次启动按"比远端还长"整份重下，
            // 表现就是进度条突然缩回 0 再慢慢爬（2026-11-04 用户反馈）。
            offset = if (part.exists()) part.length() else 0L
            val request = Request.Builder()
                .url(url)
                // 不要 gzip：压缩后 Range 的字节偏移与文件长度都对不上
                .header("Accept-Encoding", "identity")
                .apply {
                    if (offset > 0L) {
                        header("Range", "bytes=$offset-")
                        // If-Range 只认强校验：ETag 存在 .part 旁边的 sidecar 里，
                        // 暂停/续传跨进程都还在（比放内存里靠谱）
                        readValidator(part)?.let { header("If-Range", it) }
                    }
                }
                .build()

            val call = client.newCall(request)
            // 协程被取消（暂停/取消任务）时打断阻塞的 execute()
            val guard = beginCancellationGuard(call)
            try {
                call.execute().use { response ->
                    val plan = RangeDecision.of(
                        status = response.code,
                        contentRange = response.header("Content-Range"),
                        // 未知长度时 OkHttp 给 -1，先夹成 0，别让它参与"总长"推算
                        contentLength = (response.body?.contentLength() ?: 0L).coerceAtLeast(0L),
                        offset = offset,
                        expectedSize = expectedSize,
                    )

                    if (!response.isSuccessful) {
                        // 416 是"我的 .part 比远端文件还长"，按 RESTART 重来一次就够，不当失败
                        if (response.code == 416 && attempt == 1) {
                            part.delete()
                            clearValidator(part)
                            offset = 0L
                            lastError = null
                            return@use
                        }
                        lastError = ErrorMapper.ofStatus(response.code)
                        return@withContext FetchResult.Failed(lastError)
                    }

                    when (plan.action) {
                        RangeDecision.Action.RESTART -> {
                            part.delete()
                            clearValidator(part)
                            offset = 0L
                            lastError = ErrorCode.DOWNLOAD_FAILED
                            return@use
                        }

                        RangeDecision.Action.FRESH -> offset = 0L
                        RangeDecision.Action.RESUME -> Unit
                    }

                    val body = response.body ?: run {
                        return@withContext FetchResult.Failed(ErrorCode.DOWNLOAD_FAILED)
                    }
                    rememberValidator(part, response.header("ETag"))

                    val written = writeBody(body.byteStream(), part, plan.action == RangeDecision.Action.RESUME, offset, onProgress)
                    val total = plan.totalSize
                    if (total > 0L && written != total) {
                        // 保留 .part：下次能接着传，比从头下更省
                        return@withContext FetchResult.Failed(ErrorCode.DOWNLOAD_FAILED)
                    }
                    return@withContext rename(part, target)
                }
            } catch (e: CancellationException) {
                return@withContext FetchResult.Cancelled
            } catch (e: IOException) {
                // 被我们自己的 cancel() 打断的也算取消，不算网络错误
                if (coroutineContext[Job]?.isActive == false) return@withContext FetchResult.Cancelled
                lastError = ErrorCode.NETWORK
            } finally {
                guard.dispose()
            }
        }
        FetchResult.Failed(lastError ?: ErrorCode.DOWNLOAD_FAILED)
    }

    /**
     * 强 ETag 存到 `.part` 旁边的 sidecar。
     *
     * 弱校验（`W/` 开头）一律丢弃：`If-Range` 拿弱 ETag 时服务器会当成"不匹配"、
     * 直接回 200 全量，续传等于没做。`Last-Modified` 精度只到秒，同样只做兜底。
     */
    private fun rememberValidator(part: File, etag: String?) {
        val strong = etag?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("W/", ignoreCase = true) }
            ?: return
        runCatching { File(part.path + VALIDATOR_SUFFIX).writeText(strong) }
    }

    private fun readValidator(part: File): String? =
        runCatching {
            File(part.path + VALIDATOR_SUFFIX).takeIf { it.exists() }?.readText()?.trim()?.ifEmpty { null }
        }.getOrNull()

    private fun clearValidator(part: File) {
        File(part.path + VALIDATOR_SUFFIX).delete()
    }

    /** 把响应体写进 `.part`，返回**写完后的总长度**。 */
    private fun writeBody(
        input: java.io.InputStream,
        part: File,
        append: Boolean,
        startOffset: Long,
        onProgress: (Long) -> Unit,
    ): Long {
        var written = 0L
        val progress = AtomicLong(startOffset)
        java.io.FileOutputStream(part, append).use { out ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                written += read
                progress.set(startOffset + written)
                onProgress(progress.get())
            }
            out.flush()
        }
        return if (append) startOffset + written else written
    }

    private fun rename(part: File, target: File): FetchResult {
        target.delete()
        clearValidator(part)
        return if (part.renameTo(target)) {
            FetchResult.Success
        } else {
            // rename 失败（跨卷/被占用）：退化成复制 + 删源，别让用户白下
            runCatching {
                part.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
                part.delete()
            }.fold(
                onSuccess = { FetchResult.Success },
                onFailure = { FetchResult.Failed(ErrorCode.SAVE_FAILED, it) },
            )
        }
    }

    /**
     * 协程结束时（含取消）打断阻塞的 `execute()`。
     *
     * 用 `invokeOnCompletion` 而不是 `invokeOnCancellation`：前者在**正常完成**时也会回调，
     * 但那时 call 早就结束了，`cancel()` 是无害的空操作；后者需要 Job 已被取消才触发，
     * 覆盖不到"父作用域整体取消"的路径。
     */
    private suspend fun beginCancellationGuard(call: okhttp3.Call): DisposableHandle {
        val job = coroutineContext[Job]
        return job?.invokeOnCompletion {
            runCatching { call.cancel() }
        } ?: EmptyHandle
    }

    private object EmptyHandle : DisposableHandle {
        override fun dispose() = Unit
    }

    companion object {
        const val PART_SUFFIX = ".part"
        private const val VALIDATOR_SUFFIX = ".etag"
        private const val BUFFER_BYTES = 64 * 1024
        private const val MAX_ATTEMPTS = 2
    }
}
