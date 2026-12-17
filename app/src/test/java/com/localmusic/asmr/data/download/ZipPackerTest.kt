package com.localmusic.asmr.data.download

import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile

/**
 * zip 打包。
 *
 * 真写一个 zip 再读回来——这条链路（UTF-8 标志位、顶层目录、`.part` → rename）
 * 是"解压出来全是乱码"与"文件名对、内容缺半截"的唯一防线。
 */
class ZipPackerTest {

    private lateinit var root: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("s7-zip").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun sourceDir(): File = File(root, "src").apply {
        mkdirs()
        File(this, "mp3").mkdirs()
        File(this, "特典").mkdirs()
        File(this, "mp3/01_導入.mp3").writeText("audio")
        File(this, "mp3/01_導入.mp3.vtt").writeText("subtitle")
        File(this, "特典/01_特典插画.jpg").writeText("image")
    }

    @Test
    fun 打包后结构与顶层目录正确() = runTest {
        val zip = File(root, "out.zip")
        val result = ZipPacker().pack(sourceDir(), zip, "RJ01683949_标题")

        assertTrue("打包失败：${result.exceptionOrNull()}", result.isSuccess)
        ZipFile(zip).use { file ->
            val names = file.entries().toList().map { it.name }.sorted()
            assertEquals(
                listOf(
                    "RJ01683949_标题/mp3/01_導入.mp3",
                    "RJ01683949_标题/mp3/01_導入.mp3.vtt",
                    "RJ01683949_标题/特典/01_特典插画.jpg",
                ),
                names,
            )
        }
    }

    /**
     * 直接读 zip 的通用标志位（local file header 偏移 6-7）：
     * bit 11 (0x800) 置位才说明写了 UTF-8，Windows 资源管理器才不会按本地代码页解成乱码。
     * 只断言"能按 UTF-8 读回来"是不够的——本机默认就是 UTF-8，写 GBK 也读得通。
     */
    @Test
    fun 写了UTF8标志位() = runTest {
        val zip = File(root, "flag.zip")
        assertTrue(ZipPacker().pack(sourceDir(), zip, "作品").isSuccess)

        val bytes = zip.readBytes()
        assertEquals(0x50, bytes[0].toInt() and 0xFF) // P
        assertEquals(0x4B, bytes[1].toInt() and 0xFF) // K
        assertEquals(0x03, bytes[2].toInt() and 0xFF)
        assertEquals(0x04, bytes[3].toInt() and 0xFF)
        val flags = (bytes[6].toInt() and 0xFF) or ((bytes[7].toInt() and 0xFF) shl 8)
        assertTrue("通用标志位没有 UTF-8(0x800)：实际 0x${flags.toString(16)}", flags and 0x800 != 0)
    }

    @Test
    fun 打包中途的文件名带part不会留下假成品() = runTest {
        val zip = File(root, "atomic.zip")
        assertTrue(ZipPacker().pack(sourceDir(), zip, "作品").isSuccess)

        assertTrue("成品必须是 .zip", zip.exists())
        assertTrue("不能留下 .zip.part", !File(root, "atomic.zip.part").exists())
    }

    /**
     * 半成品不能进 zip：封面下载失败会留下 `cover.jpg.part` 与 `.etag`，
     * 打进去就是"解压后有个 0 字节的封面"。
     */
    @Test
    fun 半成品与sidecar不进包() = runTest {
        val src = sourceDir()
        File(src, "cover.jpg.part").writeText("half")
        File(src, "cover.jpg.part.etag").writeText("W/\"x\"")
        File(src, "mp3/01_導入.mp3.part").writeText("half")

        val zip = File(root, "clean.zip")
        assertTrue(ZipPacker().pack(src, zip, "作品").isSuccess)

        ZipFile(zip).use { file ->
            val names = file.entries().toList().map { it.name }
            assertTrue("不能有 .part", names.none { it.endsWith(".part") })
            assertTrue("不能有 .etag", names.none { it.endsWith(".etag") })
        }
    }

    /** 音轨树里恰好有顶层 `cover.jpg` 时，重复 entry 会让 ZipOutputStream 直接抛异常 */
    @Test
    fun 同名文件不会撞entry() = runTest {
        val src = File(root, "dup").apply {
            mkdirs()
            File(this, "cover.jpg").writeText("from tree")
        }
        val zip = File(root, "dup.zip")
        assertTrue("重复 entry 必须被去重，而不是抛 duplicate entry", ZipPacker().pack(src, zip, "作品").isSuccess)
    }

    @Test
    fun 空目录打包失败而不是产出一个空包() = runTest {
        val empty = File(root, "empty").apply { mkdirs() }
        val result = ZipPacker().pack(empty, File(root, "empty.zip"), "作品")
        assertTrue(result.isFailure)
    }
}
