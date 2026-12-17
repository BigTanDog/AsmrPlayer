package com.localmusic.asmr.data.download

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * 把字节写到用户选的 SAF 目标（`ACTION_CREATE_DOCUMENT` 的回调 uri）。
 *
 * 只做"复制"这一件事，不做下载：下载归 [FileFetcher]。两个方向都要支持——
 *
 * - `File → Uri`：zip 与在线图片（先落到 `filesDir`，再写进目标）；
 * - `Uri → Uri`：本地图片「另存一份」，两端都在 SAF 里，走流对拷不落临时文件。
 *
 * 不申请任何存储权限：写的是用户刚在系统对话框里点过的那一个 uri。
 */
/** 写盘抽象：下载引擎只依赖它，单测就能塞一个不碰 Android 的假实现。 */
interface FileSink {
    suspend fun copy(from: File, to: Uri): Result<Long>
}

class SafSaver(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : FileSink {

    override suspend fun copy(from: File, to: Uri): Result<Long> = withContext(io) {
        runCatching {
            val output = context.contentResolver.openOutputStream(to, "wt")
                ?: throw IOException("目标位置打不开：$to")
            output.use { out ->
                from.inputStream().use { input -> input.copyTo(out, BUFFER_BYTES) }
            }
            from.length()
        }
    }

    suspend fun copy(from: Uri, to: Uri): Result<Long> = withContext(io) {
        runCatching {
            val input = context.contentResolver.openInputStream(from)
                ?: throw IOException("源文件打不开：$from")
            var total = 0L
            // 嵌套 use：output 打不开时 input 也必须关掉（先打开的流不会自动回收）
            input.use { source ->
                val output = context.contentResolver.openOutputStream(to, "wt")
                    ?: throw IOException("目标位置打不开：$to")
                output.use { out ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                }
            }
            total
        }
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
    }
}
