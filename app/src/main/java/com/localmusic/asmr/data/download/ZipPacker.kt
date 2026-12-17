package com.localmusic.asmr.data.download

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 把下载目录打成一个 zip（TDD §9.2 / S7 计划 §5.4）。
 *
 * 三条不能省的：
 * 1. **UTF-8 文件名**：`ZipOutputStream(out, Charsets.UTF_8)` 会让 Java 自动置 zip 的 UTF-8 标志位
 *    （general purpose bit 11），Windows 资源管理器与 Android 文件管理器才会按 UTF-8 解；
 *    不指定 charset 时用平台默认（中文 Windows 上是 GBK），解压出来全是乱码。
 * 2. **顶层必须有作品文件夹**：否则解压时几十个文件直接散在目标目录里。
 * 3. **先写 `.zip.part` 再 rename**：打包中途被杀留下的是 `.part`，
 *    不会出现"文件名已经是 .zip、内容只有一半"的假成品。
 *
 * 只吃 `File`/`OutputStream`，不碰 `Context`——这样能在纯 JVM 单测里真写一个 zip 再读回来验。
 */
class ZipPacker(private val io: CoroutineDispatcher = Dispatchers.IO) {

    /**
     * @param sourceDir 已完成下载的目录（其中每个文件都是校验过长度的）
     * @param target 最终 zip 路径
     * @param topFolder zip 内顶层文件夹名（作品目录名）
     */
    suspend fun pack(
        sourceDir: File,
        target: File,
        topFolder: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<File> = withContext(io) {
        val part = File(target.parentFile, target.name + PART_SUFFIX)
        runCatching {
            // 跳过 `.part` 与 `.etag`：半截封面、ETag sidecar 都不该进 zip
            val files = sourceDir.walkTopDown()
                .filter { it.isFile && !shouldSkip(it) }
                .sortedBy { it.relativeTo(sourceDir).invariantSeparatorsPath }
                .toList()
            if (files.isEmpty()) error("没有可打包的文件")

            target.parentFile?.mkdirs()
            part.delete()
            FileOutputStream(part).use { out ->
                ZipOutputStream(out, Charsets.UTF_8).use { zip ->
                    // 重名 entry 会让 ZipOutputStream 直接抛 duplicate entry：
                    // 音轨树里恰好有同名图（例如顶层 cover.jpg）时就会撞上封面
                    val used = HashSet<String>()
                    files.forEachIndexed { index, file ->
                        val relative = file.relativeTo(sourceDir).invariantSeparatorsPath
                        val path = ZipNames.unique("$topFolder/$relative", used)
                        val entry = ZipEntry(path)
                        entry.time = file.lastModified()
                        zip.putNextEntry(entry)
                        file.inputStream().use { input -> input.copyTo(zip, BUFFER_BYTES) }
                        zip.closeEntry()
                        onProgress(index + 1, files.size)
                    }
                }
            }
            target.delete()
            if (!part.renameTo(target)) {
                part.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
                part.delete()
            }
            target
        }
    }

    companion object {
        const val PART_SUFFIX = ".part"

        /** 打包时跳过的中间产物：半截文件与 ETag sidecar 绝不能进 zip */
        private val SKIPPED_SUFFIXES = listOf(PART_SUFFIX, ".etag")

        private const val BUFFER_BYTES = 64 * 1024

        internal fun shouldSkip(file: File): Boolean =
            SKIPPED_SUFFIXES.any { file.name.endsWith(it, ignoreCase = true) }
    }
}
