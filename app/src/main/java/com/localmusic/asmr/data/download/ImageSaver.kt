package com.localmusic.asmr.data.download

import android.content.Context
import android.net.Uri
import com.localmusic.asmr.core.error.ErrorCode
import java.io.File

/**
 * 单张图片的「下载 → 存到用户选的位置」。
 *
 * 顺序是**先下再弹保存框**（S7 计划 §4.2）：弹框可能停留十几秒，
 * 先弹再下会在用户已经选好的位置留下一个空文档；先下再弹，失败时用户手上干净。
 *
 * 临时文件放 `filesDir/downloads/_img/`，不用 `cacheDir`——系统会随手清 cache，
 * 下到一半的东西被清掉就是白下。
 */
class ImageSaver(
    private val context: Context,
    private val fetcher: FileFetcher,
    private val saver: SafSaver,
) {

    val tempDir: File get() = File(context.filesDir, IMG_DIR)

    /**
     * @return 成功时 (临时文件, null)；失败时 (null, 错误码)。取消时两者都是 null。
     */
    suspend fun download(
        model: String,
        fileName: String,
        expectedSize: Long,
        onProgress: (Long) -> Unit = {},
    ): Pair<File?, ErrorCode?> {
        // 两个不同作品里的图经常同名（`01.jpg`）：文件名后面缀 model 的短哈希，
        // 否则它们会共用同一个 `.part`，续传可能把 A 的半截拼进 B
        val suffix = Integer.toHexString(model.hashCode())
        val base = ZipNames.sanitizeFile(fileName)
        val target = File(tempDir, "$suffix-$base")
        return when (val result = fetcher.fetch(model, target, expectedSize, onProgress = onProgress)) {
            FetchResult.Success -> target to null
            is FetchResult.Failed -> null to result.error
            FetchResult.Cancelled -> null to null
        }
    }

    /** 写进用户选的目标，成功后删临时文件 */
    suspend fun commit(file: File, target: Uri): Result<Unit> =
        saver.copy(file, target).map { file.delete() }.map { }

    /** 本地图的「另存一份」：两端都在 SAF 里，流对拷，不落临时文件 */
    suspend fun copyFrom(source: Uri, target: Uri): Result<Unit> =
        saver.copy(source, target).map { }

    /** 用户放弃保存：删临时文件（单图重下成本低，不留垃圾） */
    fun discard(file: File) {
        file.delete()
    }

    /** App 启动时清孤儿（上次下到一半被杀） */
    fun clearTemp() {
        tempDir.listFiles()?.forEach { it.delete() }
    }

    private companion object {
        const val IMG_DIR = "downloads/_img"
    }
}
