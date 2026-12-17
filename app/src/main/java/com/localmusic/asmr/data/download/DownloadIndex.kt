package com.localmusic.asmr.data.download

import android.content.Context
import android.net.Uri
import android.util.Log
import com.localmusic.asmr.data.local.LocalEntry
import com.localmusic.asmr.data.local.MediaKind
import com.localmusic.asmr.data.local.SafTree
import com.localmusic.asmr.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 三态角标的扫描器（S7 计划 §5.5）。
 *
 * 扫**两个授权根的并集**：内部存储与 SD 卡各放一部分作品是常态。
 * 每个根扫两处：根这一层，以及根下**名字恰好是 `ASMR` 的直接子目录**一层
 * （用户选的是 `Music` 而不是 `Music/ASMR` 时，zip 落在子目录里）。
 * 不去遍历所有子目录——`Music` 下几十个目录就是几十次 IPC，而 `ASMR` 是 PRD 约定的落点。
 *
 * 缓存是 **5 秒 TTL + 显式 invalidate**，不用目录指纹：
 * 算指纹本身就要扫一遍根目录，等于没省。
 */
class DownloadIndex(
    private val context: Context,
    private val settings: SettingsStore,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mutex = Mutex()

    private val _scan = MutableStateFlow(RootScan.EMPTY)
    val scan: StateFlow<RootScan> = _scan.asStateFlow()

    @Volatile
    private var lastScanAt = 0L

    /** 保存成功、下载完成后调用：立刻置脏并重扫 */
    fun invalidate() {
        lastScanAt = 0L
        refresh()
    }

    fun refresh(force: Boolean = false) {
        val now = clock()
        if (!force && now - lastScanAt < TTL_MS) return
        scope.launch {
            mutex.withLock {
                if (!force && clock() - lastScanAt < TTL_MS) return@withLock
                _scan.value = runCatching { doScan() }
                    .onFailure { Log.w(TAG, "扫描授权根失败，角标先按未知处理", it) }
                    .getOrElse { RootScan.EMPTY }
                lastScanAt = clock()
            }
        }
    }

    private suspend fun doScan(): RootScan = withContext(Dispatchers.IO) {
        val roots = listOfNotNull(settings.root.first(), settings.sdRoot.first())
        if (roots.isEmpty()) return@withContext RootScan.EMPTY

        var result = RootScan.EMPTY
        roots.forEach { root ->
            val entries = scanRoot(root.uri)
            if (entries == null) {
                // 这个根读失败：保留它的"已授权"，但标记整体不完整 → 扫不到的 id 报 UNKNOWN
                result = DownloadStatusRules.merge(
                    result,
                    RootScan(authorized = true, complete = false),
                )
                return@forEach
            }
            result = DownloadStatusRules.merge(result, DownloadStatusRules.scan(entries))
        }
        result
    }

    /** 根这一层 + 定向的 `ASMR` 子目录；任何一个根读失败只跳过它，不影响另一个 */
    private fun scanRoot(uri: Uri): List<LocalEntry>? = runCatching {
        val tree = SafTree(context.contentResolver, uri)
        val first = tree.children(tree.rootDocumentId)
        val nested = DownloadStatusRules.asmrChildIds(first)
            .flatMap { runCatching { tree.children(it) }.getOrDefault(emptyList()) }
        first + nested
    }.getOrNull()

    private companion object {
        const val TAG = "DownloadIndex"
        const val TTL_MS = 5_000L
    }
}
