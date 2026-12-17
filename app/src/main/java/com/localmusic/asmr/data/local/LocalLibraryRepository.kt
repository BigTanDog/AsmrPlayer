package com.localmusic.asmr.data.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import com.localmusic.asmr.core.CoverPick
import com.localmusic.asmr.core.TextDecode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 本地库的会话级索引。
 *
 * 策略见 `docs/decisions/001`：按层按需加载 + 进程内缓存，不落库。
 * 缓存必须线程安全：写入发生在 IO 线程，`refresh()` 的清理发生在主线程（决定 001 复盘）。
 *
 * 所有方法自带 `Dispatchers.IO`，调用方不需要再切线程。
 */
class LocalLibraryRepository(private val context: Context) {

    @Volatile
    private var tree: SafTree? = null

    private val childrenCache = ConcurrentHashMap<String, List<LocalEntry>>()
    private val sizeCache = ConcurrentHashMap<String, Long>()
    private val durationCache = ConcurrentHashMap<String, Long>()

    fun open(treeUri: Uri) {
        tree = SafTree(context.contentResolver, treeUri)
        clearCaches()
    }

    fun close() {
        tree = null
        clearCaches()
    }

    fun clearCaches() {
        childrenCache.clear()
        sizeCache.clear()
        durationCache.clear()
    }

    val rootDocumentId: String?
        get() = tree?.rootDocumentId

    fun documentUri(docId: String): Uri? = tree?.documentUri(docId)

    suspend fun rootDisplayName(): String? = withContext(Dispatchers.IO) {
        val t = tree ?: return@withContext null
        runCatching { t.displayName(t.rootDocumentId) }.getOrNull()
    }

    /** 刚授权、还没 open 时用：只读一次根目录显示名，用来存面包屑首级 */
    suspend fun readRootName(treeUri: Uri): String? = withContext(Dispatchers.IO) {
        val probe = SafTree(context.contentResolver, treeUri)
        runCatching { probe.displayName(probe.rootDocumentId) }.getOrNull()
    }

    /** 读一层；同层重复调用走缓存 */
    suspend fun children(docId: String): List<LocalEntry> = withContext(Dispatchers.IO) {
        childrenCache[docId]?.let { return@withContext it }
        val t = tree ?: return@withContext emptyList()
        val start = SystemClock.elapsedRealtime()
        val loaded = t.children(docId)
        // 决定 001 的推翻条件挂在单层耗时上，这里留一条可观测的日志。
        // 用 isLoggable 而不是 BuildConfig：AGP 8 默认不生成 BuildConfig，而 release 下该 tag 的默认级别是 INFO，
        // 这条 DEBUG 会被系统直接丢掉，不需要额外的编译期开关。
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            Log.d(TAG, "children($docId): ${loaded.size} 条, ${SystemClock.elapsedRealtime() - start}ms")
        }
        childrenCache[docId] = loaded
        loaded
    }

    /**
     * 作品根目录里的封面图（`decisions/008` 第 2 级）。
     *
     * 只看**这一层**，不递归：`特典图片/` 里的散图不该被当成主封面。
     * 返回 `content://` 地址，直接能喂给 `MediaMetadata.artworkUri` 与 Coil。
     */
    suspend fun coverUri(dirDocId: String?): String? = withContext(Dispatchers.IO) {
        val id = dirDocId ?: return@withContext null
        val entries = runCatching { children(id) }.getOrNull().orEmpty()
        val images = entries.filter { it.kind == MediaKind.IMAGE }
        val index = CoverPick.bestIndex(images.map { it.name })
        if (index < 0) return@withContext null
        documentUri(images[index].docId)?.toString()
    }

    /** 读字幕正文（几十 KB）。解码交给 [TextDecode]，UTF-8/GBK/BOM 都兜住 */
    suspend fun readText(docId: String): String? = withContext(Dispatchers.IO) {
        val uri = tree?.documentUri(docId) ?: return@withContext null
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                TextDecode.decode(stream.readBytes())
            }
        }.getOrNull()
    }

    suspend fun childCount(docId: String): Int? = withContext(Dispatchers.IO) {
        runCatching { children(docId).size }.getOrNull()
    }

    /**
     * 绕开缓存重查一层，返回它的指纹（PRD FR-L7）。
     *
     * 回前台时必须重新问一次 provider：缓存里的 `lastModified` 是上次遍历时的值，
     * 拿它跟缓存比永远相等，等于没做自动刷新。
     */
    suspend fun freshSignature(docId: String): Long? = withContext(Dispatchers.IO) {
        val t = tree ?: return@withContext null
        // 与 LocalViewModel 的 loadedSignature 同源：都过滤掉列表不展示的 OTHER 文件（R15）
        runCatching { visibleSignature(t.children(docId)) }.getOrNull()
    }

    /** 目录是否还在；空目录与「已删除」都返回空列表，必须靠这个区分 */
    suspend fun exists(docId: String): Boolean = withContext(Dispatchers.IO) {
        val t = tree ?: return@withContext false
        runCatching { t.exists(docId) }.getOrDefault(false)
    }

    /**
     * 递归求和。**算不完就返回 null**，让界面显示 `—`。
     *
     * 早期版本触到深度/条目上限时直接返回部分和，而调用方会把部分和永久缓存，
     * 结果是「6000 个条目的作品显示成 800MB」这种查不出来的错（决定 003）。
     *
     * 走 [children] 而不是 `SafTree.children`，这样每一层只查一次：
     * 第一层已经被列表读过，递归时直接命中缓存。
     */
    suspend fun totalSize(docId: String): Long? = withContext(Dispatchers.IO) {
        sizeCache[docId]?.let { return@withContext it }

        var total = 0L
        var visited = 0
        var truncated = false

        suspend fun walk(id: String, depth: Int) {
            if (truncated) return
            for (child in children(id)) {
                if (visited >= MAX_ENTRIES) {
                    truncated = true
                    return
                }
                visited++
                when {
                    child.kind != MediaKind.FOLDER -> total += child.sizeBytes
                    depth + 1 > MAX_DEPTH -> truncated = true
                    else -> walk(child.docId, depth + 1)
                }
            }
        }

        walk(docId, depth = 0)
        // 触到上限 → 这是部分和，不能当结果用，更不能进缓存
        if (truncated) null else total.also { sizeCache[docId] = it }
    }

    /** 读不到时长时返回 null，界面显示 `--:--`（PRD FR-L4） */
    suspend fun durationMs(docId: String): Long? = withContext(Dispatchers.IO) {
        durationCache[docId]?.let { return@withContext it }
        val uri = tree?.documentUri(docId) ?: return@withContext null
        val retriever = MediaMetadataRetriever()
        val value = try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
        value?.let { durationCache[docId] = it }
        value
    }

    private companion object {
        const val TAG = "LocalLibrary"
        const val MAX_DEPTH = 12
        const val MAX_ENTRIES = 5000
    }
}
