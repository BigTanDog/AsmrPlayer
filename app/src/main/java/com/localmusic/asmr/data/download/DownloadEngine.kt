package com.localmusic.asmr.data.download

import android.net.Uri
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLongArray

/** 任务状态机（S7 计划 §5.6）。每个状态都必须有出口，不留"卡在保存中"的洞。 */
enum class DownloadState {
    PENDING,
    DOWNLOADING,
    PAUSED,
    PACKING,
    PENDING_SAVE,
    SAVING,
    SAVED,
    FAILED,
}

data class DownloadTask(
    val plan: DownloadPlan,
    val state: DownloadState = DownloadState.PENDING,
    /** 已完成文件的字节 + 当前正在传的文件已写字节 */
    val bytesDone: Long = 0L,
    val filesDone: Int = 0,
    val bytesPerSecond: Long = 0L,
    val error: ErrorCode? = null,
    /** 打开文件清单用：不想为了一个展开区再扫一遍目录 */
    val showFiles: Boolean = false,
) {
    val id: String get() = plan.taskId
    val isActive: Boolean
        get() = state == DownloadState.PENDING ||
            state == DownloadState.DOWNLOADING ||
            state == DownloadState.PAUSED ||
            state == DownloadState.PACKING

    /** 百分比；接口没给全体积时为 null（界面改显示"n/m 个文件"） */
    val percent: Int?
        get() {
            if (!plan.sizesKnown || plan.bytesTotal <= 0L) return null
            return ((bytesDone * 100) / plan.bytesTotal).toInt().coerceIn(0, 100)
        }

    /** 剩余秒数；只有"百分比可用 + 速度可用"时才给 */
    val etaSeconds: Long?
        get() {
            if (percent == null || bytesPerSecond <= 0L) return null
            val remain = plan.bytesTotal - bytesDone
            if (remain <= 0L) return 0L
            return remain / bytesPerSecond
        }

    /** 保存失败：zip 已经打好了，只需要再选一次目标位置，**不要重下 950MB** */
    val needsReSave: Boolean
        get() = state == DownloadState.FAILED && error == ErrorCode.SAVE_FAILED
}

/**
 * 下载队列（应用内后台，S7 计划 §4.3 / §5.3）。
 *
 * 三条硬规则：
 * 1. **并发只数"正在传的文件"**：同一时刻最多 2 个连接，用 `Semaphore` 而不是"分批 2"——
 *    后者要等一批里两个都完成才起下一批，一个慢文件会让另一个并发位空着；
 * 2. **暂停 = 断开连接 + 不再起新文件**，继续时按 `.part` 续传，已完成文件不重下；
 * 3. **取消 = 先 cancel 再删目录**，反了会边删边写；`{id}.zip` 与 `.zip.part` 一起删。
 *
 * 线程模型：`jobs` / `zips` 会被 UI 线程（pause/cancel/save）与 IO 线程（下载协程）同时读写，
 * 所以都用 `ConcurrentHashMap`；进度用 `AtomicLongArray`，不让两个并发文件的回调踩同一个下标。
 */
class DownloadEngine(
    private val fetcher: RemoteFileSource,
    private val packer: ZipPacker,
    private val saver: FileSink,
    private val baseDir: File,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    private val zips = ConcurrentHashMap<String, File>()

    /**
     * 已暂停的任务 id。
     *
     * 为什么"取消 job"之外还要这个集合：取消是投递到调度器的，排队中的协程可能在取消生效前
     * 被信号量唤醒一次。有这道闸，**暂停后一个请求都不会再发**——这比"理论上会取消"更可靠，
     * 也让这条约束能被单测钉死（见 `DownloadEngineTest.暂停后不再起新文件`）。
     */
    private val paused = ConcurrentHashMap.newKeySet<String>()

    /** 保存框请求队列：宿主按顺序弹，不靠"最新那个 PENDING_SAVE"猜 */
    private val _saveQueue = MutableStateFlow<List<String>>(emptyList())
    val saveQueue: StateFlow<List<String>> = _saveQueue.asStateFlow()

    /**
     * 剩余可用空间：面板开下载前要校验"≥ 清单体积 × 2"。
     *
     * **必须先 mkdirs**：`File.usableSpace` 走 `statvfs`，路径不存在时返回 **0**，
     * 第一次点下载会被这块"空间不足"直接挡死（0.7.0 的真实 bug）。
     */
    fun availableBytes(): Long {
        runCatching { baseDir.mkdirs() }
        return baseDir.usableSpace
    }

    fun find(id: String): DownloadTask? = _tasks.value.firstOrNull { it.id == id }

    /** 仅供单测：确认暂停真的取消到了具体 job，而不是"状态改了但协程还在跑" */
    internal fun hasRunningJob(id: String): Boolean = jobs[id]?.isActive == true

    /**
     * 入队。
     *
     * @return false 表示同 id（同作品同格式）已有活动任务，调用方应提示"已经在下载"而不是再建一个
     */
    fun enqueue(plan: DownloadPlan): Boolean {
        if (plan.isEmpty) return false
        val existing = find(plan.taskId)
        if (existing != null && existing.state != DownloadState.FAILED && existing.state != DownloadState.SAVED) {
            return false
        }
        _tasks.update { list ->
            list.filterNot { it.id == plan.taskId } + DownloadTask(plan = plan)
        }
        start(plan.taskId)
        return true
    }

    fun pause(id: String) {
        val task = find(id) ?: return
        if (task.state != DownloadState.DOWNLOADING && task.state != DownloadState.PENDING) return
        paused.add(id)
        jobs.remove(id)?.cancel()
        patch(id) { it.copy(state = DownloadState.PAUSED, bytesPerSecond = 0L) }
    }

    fun resume(id: String) {
        val task = find(id) ?: return
        if (task.state != DownloadState.PAUSED && task.state != DownloadState.FAILED) return
        paused.remove(id)
        start(id)
    }

    /** 取消并清掉临时目录与 zip（含 `.zip.part`）。已保存到用户目录的文件不动。 */
    fun cancel(id: String) {
        paused.remove(id)
        jobs.remove(id)?.cancel()
        _saveQueue.update { it - id }
        scope.launch { deleteArtifacts(id) }
        _tasks.update { list -> list.filterNot { it.id == id } }
    }

    /** 移除已完成/失败的记录 */
    fun remove(id: String) {
        val task = find(id) ?: return
        if (task.isActive) return
        jobs.remove(id)?.cancel()
        _saveQueue.update { it - id }
        _tasks.update { list -> list.filterNot { it.id == id } }
        // 大任务失败目录可能有上百 MB，不能在主线程 deleteRecursively
        scope.launch { deleteArtifacts(id) }
    }

    fun clearFinished() {
        _tasks.value.filter { it.state == DownloadState.SAVED || it.state == DownloadState.FAILED }
            .forEach { remove(it.id) }
    }

    /** 展开/收起"文件清单"（FR-DL4） */
    fun toggleFiles(id: String) = patch(id) { it.copy(showFiles = !it.showFiles) }

    /**
     * 请求弹保存框。
     *
     * 下载页的「保存」按钮走这里，**不能直接 markSaving**：宿主只认这个队列，
     * 直接把状态改成 SAVING 会让任务永远停在"正在保存"（0.7.0 的真实 bug）。
     */
    fun requestSave(id: String) {
        val task = find(id) ?: return
        if (task.state != DownloadState.PENDING_SAVE && !task.needsReSave) return
        patch(id) { it.copy(state = DownloadState.PENDING_SAVE, error = null) }
        _saveQueue.update { queue -> if (id in queue) queue else queue + id }
    }

    /** 宿主取到队首、准备弹框前调用 */
    fun markSaving(id: String) = patch(id) { it.copy(state = DownloadState.SAVING) }

    /** 用户取消保存：回到待保存，临时文件保留（用户 2026-11-04 拍板），**不再自动重弹** */
    fun saveCancelled(id: String) {
        _saveQueue.update { it - id }
        patch(id) { it.copy(state = DownloadState.PENDING_SAVE) }
    }

    /** 真正写进用户选的位置。完成后状态变 [DownloadState.SAVED]，由宿主观察后提示 */
    fun save(id: String, target: Uri) {
        _saveQueue.update { it - id }
        val zip = zips[id]
        if (zip == null || !zip.exists()) {
            patch(id) { it.copy(state = DownloadState.FAILED, error = ErrorCode.SAVE_FAILED) }
            return
        }
        patch(id) { it.copy(state = DownloadState.SAVING) }
        scope.launch {
            saver.copy(zip, target).fold(
                onSuccess = {
                    deleteArtifacts(id)
                    patch(id) { it.copy(state = DownloadState.SAVED, error = null) }
                },
                onFailure = { patch(id) { it.copy(state = DownloadState.FAILED, error = ErrorCode.SAVE_FAILED) } },
            )
        }
    }

    /**
     * 启动时清孤儿：没有活动任务的临时目录 / zip / `.part`，按 mtime 超过 [ORPHAN_AGE_MS] 才删。
     *
     * 为什么需要：进程被杀后任务表清空，但 `filesDir/downloads/{id}/` 与 `{id}.zip.part` 还在，
     * 一个 950MB 的作品就是 2GB 垃圾，用户不一定会想到去清应用数据。
     */
    fun cleanupOrphans(now: Long = clock()) {
        scope.launch {
            val keep = jobs.keys + _tasks.value.map { it.id }
            baseDir.listFiles()?.forEach { entry ->
                val owner = entry.name.substringBefore('.').substringBeforeLast(SUFFIX_SEP)
                if (owner in keep) return@forEach
                val old = now - entry.lastModified() > ORPHAN_AGE_MS
                if (old) runCatching { entry.deleteRecursively() }
            }
        }
    }

    // ---------------- 内部 ----------------

    private fun start(id: String) {
        paused.remove(id)
        jobs.remove(id)?.cancel()
        patch(id) { it.copy(state = DownloadState.DOWNLOADING, error = null, bytesPerSecond = 0L, showFiles = false) }
        jobs[id] = scope.launch {
            val task = find(id) ?: return@launch
            val plan = task.plan
            runCatching { baseDir.mkdirs() }
            val dir = File(baseDir, id).apply { mkdirs() }

            try {
                var filesDone = plan.sources.count { isComplete(it, dir) }
                var bytesDone = plan.sources.filter { isComplete(it, dir) }.sumOf { lengthOf(it, dir) }
                emitProgress(id, filesDone, bytesDone, force = true)

                // 长度超了（远端变小）先删，否则续传会一直 416
                plan.sources.forEach { source ->
                    val target = File(dir, source.entryPath)
                    if (source.sizeBytes > 0 && target.length() > source.sizeBytes) {
                        target.delete()
                        File(target.parentFile, target.name + FileFetcher.PART_SUFFIX).delete()
                    }
                }

                val progress = AtomicLongArray(plan.sources.size)
                plan.sources.forEachIndexed { index, source ->
                    if (isComplete(source, dir)) progress.set(index, lengthOf(source, dir))
                }
                val gate = Semaphore(CONCURRENCY)

                coroutineScope {
                    plan.sources.withIndex()
                        .filterNot { (_, source) -> isComplete(source, dir) }
                        .map { (index, source) ->
                            async {
                                gate.withPermit {
                                    ensureActive()
                                    // 排队等信号的协程可能在"取消"生效前被唤醒：这里再挡一次
                                    if (id in paused) return@withPermit FetchResult.Cancelled
                                    val target = File(dir, source.entryPath)
                                    fetcher.fetch(source.url, target, source.sizeBytes) { written ->
                                        // 单文件进度只增不减：续传/重试时 FileFetcher 可能先报一个小值
                                        // 再涨回来，直接 set 会让总量往回缩（进度条"缩短又恢复"）
                                        if (written > progress.get(index)) progress.set(index, written)
                                        // 只取 progressSum：它已含"开头就下完"的那些文件
                                        // （283 行预置过）。再加上面的 bytesDone 会重复计数，
                                        // 续传任务会一上来就顶到 100%
                                        emitProgress(id, filesDone, progressSum(progress, plan.sources, dir))
                                    }
                                }
                            }
                        }
                        .awaitAll()
                        .forEach { result ->
                            // 被暂停挡下的那些直接当取消处理，不能当成"下完了"往下打包
                            if (result == FetchResult.Cancelled && id in paused) {
                                throw CancellationException("paused")
                            }
                            // coroutineScope 不是 inline，不能 return@launch；用异常把失败带出去
                            when (result) {
                                is FetchResult.Failed -> throw FetchFailure(result.error)
                                FetchResult.Cancelled -> throw CancellationException("cancelled")
                                FetchResult.Success -> Unit
                            }
                        }
                }

                filesDone = plan.sources.count { isComplete(it, dir) }
                bytesDone = plan.sources.filter { isComplete(it, dir) }.sumOf { lengthOf(it, dir) }
                emitProgress(id, filesDone, bytesDone, force = true)

                ensureActive()
                fetchCover(id, plan, dir)

                ensureActive()
                patch(id) { it.copy(state = DownloadState.PACKING, bytesPerSecond = 0L) }
                val zip = File(baseDir, "$id.zip")
                packer.pack(dir, zip, plan.dirName).getOrElse { throw it }
                zips[id] = zip
                patch(id) { it.copy(state = DownloadState.PENDING_SAVE) }
                _saveQueue.update { queue -> if (id in queue) queue else queue + id }
            } catch (e: CancellationException) {
                // 暂停/取消：状态由 pause()/cancel() 负责，这里不覆盖
                throw e
            } catch (e: FetchFailure) {
                patch(id) { it.copy(state = DownloadState.FAILED, error = e.error) }
            } catch (t: Throwable) {
                patch(id) { it.copy(state = DownloadState.FAILED, error = ErrorMapper.of(t)) }
            } finally {
                jobs.remove(id)
            }
        }
    }

    /**
     * 封面单独取（它不在音轨树里）。
     *
     * 两个细节：
     * - **不能用 `runCatching`**：它会把 `CancellationException` 一起吞掉，
     *   用户在封面阶段点暂停/取消时协程继续往下走，把 PAUSED 覆盖成 PENDING_SAVE。
     * - 失败要清掉 `cover.jpg.part` / `.etag`，否则它们会被打进 zip（半截封面）。
     */
    private suspend fun fetchCover(id: String, plan: DownloadPlan, dir: File) {
        val url = plan.coverUrl ?: return
        val cover = File(dir, COVER_NAME)
        val result = try {
            fetcher.fetch(url, cover, 0L) { }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            null
        }
        if (result != FetchResult.Success) {
            cover.delete()
            File(dir, "$COVER_NAME${FileFetcher.PART_SUFFIX}").delete()
            File(dir, "$COVER_NAME${FileFetcher.PART_SUFFIX}${VALIDATOR_SUFFIX}").delete()
            File(dir, "$COVER_NAME$VALIDATOR_SUFFIX").delete()
        }
    }

    /** 进度更新节流：每 200ms 一次，但**文件边界一定上报**（否则最后一个文件的最终值会被吞掉） */
    private fun emitProgress(id: String, filesDone: Int, bytesDone: Long, force: Boolean = false) {
        val now = clock()
        val task = find(id) ?: return
        val state = emitState.getOrPut(id) { longArrayOf(0L, 0L) }
        val elapsed = now - state[0]
        val finished = bytesDone >= task.plan.bytesTotal && task.plan.bytesTotal > 0L
        if (!force && elapsed < PROGRESS_INTERVAL_MS && !finished) return

        val delta = bytesDone - state[1]
        val speed = if (elapsed > 0L && delta > 0L) delta * 1000L / elapsed else task.bytesPerSecond
        state[0] = now
        state[1] = bytesDone
        patch(id) {
            it.copy(
                // 任务级也取高水位：真重下（服务器不认 Range、416 归零）时进度**停住**而不是往回缩。
                // 2026-11-04 用户反馈"进度条偶尔缩短然后又恢复正常"，就是这里往回走了。
                bytesDone = maxOf(it.bytesDone, bytesDone).coerceAtLeast(0L),
                filesDone = filesDone,
                bytesPerSecond = if (finished) 0L else speed,
            )
        }
    }

    private fun progressSum(progress: AtomicLongArray, sources: List<DownloadSource>, dir: File): Long {
        var sum = 0L
        for (index in sources.indices) {
            val value = progress.get(index)
            sum += if (value > 0L) value else if (isComplete(sources[index], dir)) lengthOf(sources[index], dir) else 0L
        }
        return sum
    }

    /**
     * 这个文件下完了没有。
     *
     * **不能只看 `length == size`**：接口没给 size 的文件（`sizeBytes == 0`）会永远被判成"没下完"，
     * 于是每次继续都重下、文件数永远显示 0。
     * 判据改成"成品文件存在"——半成品只叫 `.part`，`FileFetcher` 校验通过才 rename。
     */
    private fun isComplete(source: DownloadSource, dir: File): Boolean {
        val file = File(dir, source.entryPath)
        if (!file.exists()) return false
        if (source.sizeBytes <= 0L) return true
        return file.length() == source.sizeBytes
    }

    private fun lengthOf(source: DownloadSource, dir: File): Long =
        if (source.sizeBytes > 0L) source.sizeBytes else File(dir, source.entryPath).length()

    /** 删干净：源目录 + `{id}.zip` + `{id}.zip.part` */
    private fun deleteArtifacts(id: String) {
        zips.remove(id)?.delete()
        runCatching { File(baseDir, id).deleteRecursively() }
        runCatching { File(baseDir, "$id.zip").delete() }
        runCatching { File(baseDir, "$id.zip${ZipPacker.PART_SUFFIX}").delete() }
    }

    private fun patch(id: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    private companion object {
        const val CONCURRENCY = 2
        const val PROGRESS_INTERVAL_MS = 200L
        const val COVER_NAME = "cover.jpg"
        const val VALIDATOR_SUFFIX = ".etag"
        const val SUFFIX_SEP = "."
        /** 孤儿目录超过一天才删，避免误删刚被系统杀掉、用户马上要续传的任务 */
        const val ORPHAN_AGE_MS = 24L * 60 * 60 * 1000
    }

    /** taskId → [上次上报时间, 上次上报字节] */
    private val emitState = ConcurrentHashMap<String, LongArray>()

    /** 单文件失败：跨 coroutineScope 传递，避免"只能 return@launch"的语法限制 */
    private class FetchFailure(val error: ErrorCode) : Exception("fetch failed: $error")
}
