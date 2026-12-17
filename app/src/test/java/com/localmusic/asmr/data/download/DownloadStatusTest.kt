package com.localmusic.asmr.data.download

import com.localmusic.asmr.data.local.LocalEntry
import com.localmusic.asmr.data.local.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 三态判定。
 *
 * 每条都对应一个会"谎报状态"的场景：没授权时说未下载、zip 和文件夹同时存在时说待解压、
 * `source_id` 为空时把它当 `null` 去比。
 */
class DownloadStatusTest {

    private fun dir(name: String) = LocalEntry(docId = name, name = name, kind = MediaKind.FOLDER)
    private fun zip(name: String) = LocalEntry(docId = name, name = name, kind = MediaKind.ARCHIVE)

    private fun scanOf(vararg entries: LocalEntry) = DownloadStatusRules.scan(entries.toList())

    @Test
    fun 本地与待解压按名字判定() {
        val scan = scanOf(dir("RJ01683949_标题"), zip("RJ01683950_另一个.zip"))

        assertEquals(DownloadStatus.LOCAL, DownloadStatusRules.of("RJ01683949", scan))
        assertEquals(DownloadStatus.NEED_UNZIP, DownloadStatusRules.of("RJ01683950", scan))
        assertEquals(DownloadStatus.NOT_DOWNLOADED, DownloadStatusRules.of("RJ01683951", scan))
    }

    /** 两边同时存在 = 已经解压过、zip 是没删的残留。这时说"待解压"是错的。 */
    @Test
    fun 同时存在时本地优先() {
        val scan = scanOf(dir("RJ01683949_标题"), zip("RJ01683949_标题.zip"))
        assertEquals(DownloadStatus.LOCAL, DownloadStatusRules.of("RJ01683949", scan))
    }

    /**
     * 没授权 ≠ 未下载。这条错了，用户在"还没选音乐目录"时会看到满屏"未下载"，
     * 以为下载的东西丢了。
     */
    @Test
    fun 未授权是未知不是未下载() {
        assertEquals(DownloadStatus.UNKNOWN, DownloadStatusRules.of("RJ01683949", RootScan.EMPTY))
        assertEquals(
            DownloadStatus.UNKNOWN,
            DownloadStatusRules.of("RJ01683949", RootScan(dirIds = setOf("RJ01683949"))),
        )
    }

    @Test
    fun sourceId为空一律未知() {
        val scan = scanOf(dir("RJ01683949_标题"))
        assertEquals(DownloadStatus.UNKNOWN, DownloadStatusRules.of(null, scan))
        assertEquals(DownloadStatus.UNKNOWN, DownloadStatusRules.of("   ", scan))
    }

    /** 接口给的 RJ 号大小写不稳定，比对必须统一大写 */
    @Test
    fun 大小写不敏感且非RJ前缀不算作品() {
        val scan = scanOf(dir("RJ01683949_标题"), dir("某人的收藏夹"))
        assertEquals(DownloadStatus.LOCAL, DownloadStatusRules.of("rj01683949", scan))
        assertEquals(DownloadStatus.NOT_DOWNLOADED, DownloadStatusRules.of("RJ99999999", scan))
    }

    /** 两个授权根取并集：内部存储与 SD 卡各放一部分是常态 */
    @Test
    fun 两个根合并() {
        val a = scanOf(dir("RJ00000001_a"))
        val b = scanOf(zip("RJ00000002_b.zip"))
        val merged = DownloadStatusRules.merge(a, b)

        assertEquals(DownloadStatus.LOCAL, DownloadStatusRules.of("RJ00000001", merged))
        assertEquals(DownloadStatus.NEED_UNZIP, DownloadStatusRules.of("RJ00000002", merged))
    }

    /**
     * 一个根读失败时，扫不到的作品只能是 UNKNOWN。
     * 报「未下载」会让用户以为文件丢了（作品可能就在那个读挂的根上）。
     */
    @Test
    fun 有根没扫成功时扫不到算未知() {
        val partial = RootScan(dirIds = setOf("RJ00000001"), authorized = true, complete = false)
        assertEquals(DownloadStatus.LOCAL, DownloadStatusRules.of("RJ00000001", partial))
        assertEquals(DownloadStatus.UNKNOWN, DownloadStatusRules.of("RJ00000002", partial))

        val full = partial.copy(complete = true)
        assertEquals(DownloadStatus.NOT_DOWNLOADED, DownloadStatusRules.of("RJ00000002", full))
    }

    /** 目录名判定与 zip 正则都要大小写不敏感，否则小写 `rj123_标题` 被判成"不是作品" */
    @Test
    fun 小写目录也认() {
        val scan = scanOf(dir("rj01683949_标题"))
        assertEquals(DownloadStatus.LOCAL, DownloadStatusRules.of("RJ01683949", scan))
    }

    /** 用户把 Music 授权为根时，zip 落在 Music/ASMR 子目录里，必须把这一层也扫进来 */
    @Test
    fun 根下的ASMR子目录也要扫() {
        val first = listOf(
            dir("Music 下的其他目录"),
            LocalEntry(docId = "asmr", name = "ASMR", kind = MediaKind.FOLDER),
        )
        assertEquals(listOf("asmr"), DownloadStatusRules.asmrChildIds(first))

        val nested = listOf(zip("RJ01683949_标题.zip"))
        val scan = DownloadStatusRules.scan(nested)
        assertEquals(DownloadStatus.NEED_UNZIP, DownloadStatusRules.of("RJ01683949", scan))
    }
}
