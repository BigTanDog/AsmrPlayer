package com.localmusic.asmr.feature.feed

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMapper
import com.localmusic.asmr.data.auth.AuthStore
import com.localmusic.asmr.data.remote.AsmrApi
import com.localmusic.asmr.data.remote.WorkFeed
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.data.remote.dto.WorksResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 通用作品流分页 ViewModel（收藏页 / 标签内作品流共用）。
 *
 * 复用现成的 [WorkFeed]（去重 + 按页判 hasMore + 防重入 + generation），
 * 这里只负责：**取数走哪个接口**、加载态、错误态。
 *
 * 与 `OnlineViewModel` 的差别只有一个：它多了一堆"排序/筛选/搜索"的页面状态，
 * 而收藏与标签页的顺序是服务端定的，页面上没有可调项。
 */
class WorksFeedViewModel(
    private val api: AsmrApi,
    private val authStore: AuthStore,
    initialSource: FeedSource,
    /**
     * 播放列表收藏变更信号（R24）：当前源是 [FeedSource.Playlist] 时，收到变化就重取首屏，
     * 保证刚在详情页收藏的作品能在对应播放列表里看到。其余源（作品流 / 收藏）不受影响。
     */
    favoriteRevision: StateFlow<Int>,
) : ViewModel() {

    /**
     * 当前数据源。**可变**是为了让页面只持有一个 ViewModel：
     * 收藏页换档、标签流点 ✕ 都只切数据源并重取，而不是换 key 新建一个
     * （换 key 会在 Activity 的 ViewModelStore 里留下永不回收的旧实例）。
     */
    private var source: FeedSource = initialSource

    data class UiState(
        val items: List<WorkDto> = emptyList(),
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val endReached: Boolean = false,
        /** 首屏错误：列表为空时整屏展示 */
        val error: ErrorCode? = null,
        /** 翻页错误：列表还在，底部给一行"加载失败，点击重试" */
        val loadMoreError: ErrorCode? = null,
    )

    private val feed = WorkFeed()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var firstPageJob: Job? = null
    private var loadMoreJob: Job? = null

    /** 与 `OnlineViewModel` 同一套：reset 后丢弃在途结果，避免空结果把 endReached 判死 */
    private var generation = 0

    init {
        refresh()
        viewModelScope.launch {
            // drop(1)：首值是当前版本号，VM 初次创建时由上面的 refresh() 取数；
            // 只有之后真的发生收藏变更才刷新（无变化时保持「关页再进不重取」）
            favoriteRevision.drop(1).collect {
                if (source is FeedSource.Playlist) refresh()
            }
        }
    }

    /** 重试 / 同条件重取：失败时保留已有列表（PRD FR-O8） */
    fun refresh() = reload(keepItems = true)

    private fun reload(keepItems: Boolean) {
        generation++
        feed.reset()
        firstPageJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        _state.update {
            it.copy(
                items = if (keepItems) it.items else emptyList(),
                loading = true,
                loadingMore = false,
                endReached = false,
                error = null,
                loadMoreError = null,
            )
        }
        val gen = generation
        firstPageJob = viewModelScope.launch { loadFirstPage(gen) }
    }

    /**
     * 换数据源（收藏换档 / 标签流点 ✕）。
     *
     * 同一个源直接返回——否则每次重组都会白白重取一次首屏。
     * 换了源必须清空旧列表并从第 1 页重取，正是 PRD FR-A8 对「✕ 清除标签」的要求。
     */
    fun setSource(newSource: FeedSource) {
        if (newSource.stableKey == source.stableKey) return
        source = newSource
        reload(keepItems = false)
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.endReached) return
        if (!feed.hasMore) {
            _state.update { it.copy(endReached = true) }
            return
        }
        val gen = generation
        _state.update { it.copy(loadingMore = true, loadMoreError = null) }
        loadMoreJob = viewModelScope.launch {
            try {
                feed.loadMore { page -> fetch(page) }
                if (gen != generation) return@launch
                _state.update {
                    it.copy(
                        items = feed.snapshot(),
                        loadingMore = false,
                        endReached = !feed.hasMore,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                Log.e(TAG, "loadMore failed", e)
                // 保留已有列表：翻页失败不该把已经看到的内容清空
                _state.update { it.copy(loadingMore = false, loadMoreError = ErrorMapper.of(e)) }
            }
        }
    }

    private suspend fun loadFirstPage(gen: Int) {
        try {
            // 收藏与标签流都要带 token：先把凭据读进内存，否则首个请求会是匿名的（401）
            authStore.ensureLoaded()
            feed.loadMore { page -> fetch(page) }
            if (gen != generation) return
            _state.update {
                it.copy(items = feed.snapshot(), loading = false, endReached = !feed.hasMore, error = null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (gen != generation) return
            Log.e(TAG, "first page failed", e)
            _state.update { it.copy(loading = false, error = ErrorMapper.of(e)) }
        }
    }

    private suspend fun fetch(page: Int): WorksResponse = when (val current = source) {
        is FeedSource.Works -> api.works(page = page)
        is FeedSource.Review -> api.reviews(page = page, filter = current.filter.apiFilter)
        is FeedSource.Playlist -> api.playlistWorks(id = current.id, page = page)
    }

    companion object {
        private const val TAG = "Feed"

        fun factory(
            api: AsmrApi,
            authStore: AuthStore,
            initialSource: FeedSource,
            favoriteRevision: StateFlow<Int>,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { WorksFeedViewModel(api, authStore, initialSource, favoriteRevision) }
        }
    }
}
