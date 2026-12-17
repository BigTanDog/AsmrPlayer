package com.localmusic.asmr.data.remote

import com.localmusic.asmr.data.remote.dto.PaginationDto
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.data.remote.dto.WorksResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分页器的三条规则（TDD §6.8），任何一条漏了都会在真机上表现为"列表坏了"。
 */
class WorkFeedTest {

    private fun work(id: Long) = WorkDto(id = id, title = "w$id")

    private fun response(ids: List<Long>, total: Int) =
        WorksResponse(
            works = ids.map(::work),
            pagination = PaginationDto(currentPage = 1, pageSize = 20, totalCount = total),
        )

    @Test
    fun duplicatesAreRemoved() = runTest {
        val feed = WorkFeed(pageSize = 2)
        feed.loadMore { response(listOf(1, 1, 2), total = 4) }
        assertEquals(listOf(1L, 2L), feed.snapshot().map { it.id })
    }

    @Test
    fun hasMoreIsComputedFromPagesNotItemCount() = runTest {
        val feed = WorkFeed(pageSize = 2)
        feed.loadMore { response(listOf(1, 2), total = 10) }
        // 取了 1 页，共 2 条，但 total 是 10 —— 必须还有下一页
        assertTrue(feed.hasMore)
        assertEquals(2, feed.snapshot().size)
    }

    @Test
    fun emptyPageStopsTheFeed() = runTest {
        val feed = WorkFeed(pageSize = 2)
        feed.loadMore { response(emptyList(), total = 0) }
        assertFalse(feed.hasMore)
    }

    @Test
    fun concurrentLoadNeverRequestsTheSamePageTwice() = runTest {
        val requestedPages = mutableListOf<Int>()
        val feed = WorkFeed(pageSize = 2)
        val a = async {
            feed.loadMore { page -> requestedPages += page; response(listOf(1, 2), total = 100) }
        }
        val b = async {
            feed.loadMore { page -> requestedPages += page; response(listOf(3, 4), total = 100) }
        }
        a.await()
        b.await()

        assertEquals("同一页不能被请求两次", requestedPages.size, requestedPages.toSet().size)
        assertEquals(listOf(1, 2), requestedPages.sorted())
        assertEquals("条目不能重复", 4, feed.snapshot().map { it.id }.toSet().size)
    }

    @Test
    fun resetDuringInFlightLoadDiscardsTheStalePage() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val feed = WorkFeed(pageSize = 2)

        val job = async {
            feed.loadMore {
                started.complete(Unit)
                release.await()
                response(listOf(1, 2), total = 100)
            }
        }

        started.await()
        feed.reset()            // 下拉刷新发生在这时
        release.complete(Unit)  // 旧请求这才返回

        assertEquals("旧代次的结果必须丢弃", 0, job.await().size)
        assertTrue("刷新后的列表不能被旧数据填满", feed.snapshot().isEmpty())
    }

    @Test
    fun resetClearsEverything() = runTest {
        val feed = WorkFeed(pageSize = 2)
        feed.loadMore { response(listOf(1, 2), total = 10) }
        feed.reset()
        assertTrue(feed.snapshot().isEmpty())
        assertTrue(feed.hasMore)
    }
}
