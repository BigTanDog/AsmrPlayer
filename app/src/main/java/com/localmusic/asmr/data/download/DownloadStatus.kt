package com.localmusic.asmr.data.download

import com.localmusic.asmr.data.local.LocalEntry
import com.localmusic.asmr.data.local.MediaKind
import com.localmusic.asmr.data.local.isWorkDirectory

/**
 * 作品的三态（PRD §6.3 / TDD §9.4）。
 *
 * `UNKNOWN` 是**独立的一态，不是"未下载"**：
 * 没授权 SAF、`source_id` 为空、扫描失败，都不该谎报"这个作品没下过"。
 * 界面在 UNKNOWN 时**不显示任何角标**。
 */
enum class DownloadStatus {
    UNKNOWN,
    NOT_DOWNLOADED,
    NEED_UNZIP,
    LOCAL,
}

/**
 * 扫一层目录得到的结果。**只认目录名，不写任何下载记录**——
 * 用户手动删掉 zip 后状态必须自动回到「未下载」，重装 App 后重新授权也要立刻正确。
 */
data class RootScan(
    val dirIds: Set<String> = emptySet(),
    val zipIds: Set<String> = emptySet(),
    val authorized: Boolean = false,
    /**
     * **每一个**授权根都读成功了。
     *
     * 为 false 时，扫不到的 id 只能是 UNKNOWN：作品可能就在那个读失败的根上，
     * 报「未下载」是谎报（用户会以为文件丢了）。
     */
    val complete: Boolean = true,
) {
    companion object {
        val EMPTY = RootScan()
    }
}

object DownloadStatusRules {

    /** `RJ01683949_标题.zip`；大小写都收（接口给的 RJ 号大小写并不稳定） */
    private val ZIP_NAME = Regex("^RJ\\d+_.*\\.zip$", RegexOption.IGNORE_CASE)

    /** `RJ01683949_标题` → `RJ01683949`。取不到就 null，绝不返回空串兜底。 */
    fun idOf(name: String): String? =
        name.substringBefore('_').uppercase().takeIf { it.isNotBlank() }

    /** 授权根下那个约定的子目录名（PRD 的 `Music/ASMR`） */
    const val ASMR_DIR_NAME = "ASMR"

    /**
     * 根这一层里哪些是 `ASMR` 子目录。
     *
     * 用户把 `Music` 授权为根时，zip 落在 `Music/ASMR` 里，只扫根一层永远看不到——
     * 所以要多扫这一层。**定向而不遍历**：`Music` 下几十个目录就是几十次 IPC。
     */
    fun asmrChildIds(entries: List<LocalEntry>): List<String> =
        entries.filter { it.kind == MediaKind.FOLDER && it.name.equals(ASMR_DIR_NAME, ignoreCase = true) }
            .map { it.docId }

    /** 扫一层：目录与 zip 都按"RJ号_"前缀判定。 */
    fun scan(entries: List<LocalEntry>): RootScan = RootScan(
        dirIds = entries
            .filter { it.kind == MediaKind.FOLDER && isWorkDirectory(it.name, ignoreCase = true) }
            .mapNotNull { idOf(it.name) }
            .toSet(),
        zipIds = entries
            .filter { it.kind == MediaKind.ARCHIVE && ZIP_NAME.matches(it.name) }
            .mapNotNull { idOf(it.name.removeSuffix(".zip").removeSuffix(".ZIP")) }
            .toSet(),
        authorized = true,
    )

    /** 两个授权根取并集：内部存储与 SD 卡各下一部分作品是常态 */
    fun merge(a: RootScan, b: RootScan): RootScan = RootScan(
        dirIds = a.dirIds + b.dirIds,
        zipIds = a.zipIds + b.zipIds,
        authorized = a.authorized || b.authorized,
        complete = a.complete && b.complete,
    )

    /**
     * 判定单个作品。
     *
     * 「本地」优先于「待解压」：两边同时存在时，说明已经解压完（或手工解压过），
     * zip 只是没删的残留，这时候提示"待解压"是错的。
     */
    fun of(sourceId: String?, scan: RootScan): DownloadStatus {
        val id = sourceId?.takeIf { it.isNotBlank() }?.uppercase() ?: return DownloadStatus.UNKNOWN
        if (!scan.authorized) return DownloadStatus.UNKNOWN
        return when {
            id in scan.dirIds -> DownloadStatus.LOCAL
            id in scan.zipIds -> DownloadStatus.NEED_UNZIP
            // 有根没读成功时不能断言"没下过"
            !scan.complete -> DownloadStatus.UNKNOWN
            else -> DownloadStatus.NOT_DOWNLOADED
        }
    }
}
