package com.localmusic.asmr.data.remote

import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.data.remote.dto.WorksResponse
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 作品流的分页器（TDD §6.8）。
 *
 * 三个必须做对的地方，任何一个漏了都会在真机上表现为"列表坏了"：
 * 1. **按 id 去重**：`order=random` 时接口会返回重复条目；
 * 2. **`hasMore` 按已取页数算**，不能按 `items.size < total`——去重后 size 永远追不上 total；
 * 3. **防重入**：`LazyColumn` 的触底检测在组合期容易连触两次，并发请求同一页会让 `page` 加两次。
 *
 * [fetch] 作为参数传入，便于单测用假的响应序列验证上面三条。
 */
class WorkFeed(private val pageSize: Int = AsmrApi.PAGE_SIZE) {

    private val items = ArrayList<WorkDto>()
    private val seen = HashSet<Long>()
    private val mutex = Mutex()

    private var page = 0
    private var total = 0
    private var loading = false

    /**
     * 代次。`reset()` 会 +1，在途的 `loadMore` 回来时对不上就丢弃结果。
     *
     * 没有这个的话：滚到底触发加载（在途）→ 下拉刷新清空列表 → 旧请求返回，
     * 把旧数据写回去，而且 `page` 从 0 变 1，新列表的第一页永远缺失。
     */
    private var generation = 0

    val hasMore: Boolean get() = total == 0 || page * pageSize < total

    fun snapshot(): List<WorkDto> = items.toList()

    fun reset() {
        generation++
        items.clear()
        seen.clear()
        page = 0
        total = 0
        loading = false
    }

    /**
     * 取下一页。
     *
     * **网络请求不持锁**：锁只罩住"判定 + 占位"和"落地"两小段。
     * 早期实现把整个 `fetch` 放在 `mutex.withLock` 里，慢网下用户切排序时，
     * 新的首屏请求要排在旧请求后面等它超时（S5 修复轮 次级-2）。
     *
     * @return 本次新增的条目（去重后）；空表示没有新内容
     */
    suspend fun loadMore(fetch: suspend (Int) -> WorksResponse): List<WorkDto> {
        val (nextPage, startedAtGeneration) = mutex.withLock {
            if (loading || !hasMore) return emptyList()
            loading = true
            (page + 1) to generation
        }

        val response = try {
            fetch(nextPage)
        } catch (e: Throwable) {
            // 只有代次没变才由我们清 loading；代次变了说明 reset() 已经清过，且新请求可能正在跑
            mutex.withLock { if (startedAtGeneration == generation) loading = false }
            throw e
        }

        return mutex.withLock {
            // 期间被 reset 过：这批数据属于上一个代次，直接丢弃，别污染新列表
            if (startedAtGeneration != generation) return@withLock emptyList()
            try {
                val received = response.works.orEmpty()
                val added = ArrayList<WorkDto>(received.size)
                received.forEach { work ->
                    if (seen.add(work.id)) {
                        items += work
                        added += work
                    }
                }
                page += 1
                response.pagination?.totalCount?.takeIf { it > 0 }?.let { total = it }
                // 空页兜底：防止 total 缺失时无限请求同一页
                if (received.isEmpty()) total = page * pageSize
                added
            } finally {
                loading = false
            }
        }
    }
}
