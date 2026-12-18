package com.localmusic.asmr.feature.personal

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
import com.localmusic.asmr.data.remote.dto.PlaylistDto
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 播放列表（标签）列表的分页。
 *
 * 没有复用 `WorkFeed`：那是按 `id: Long` 去重的工作流分页器，而这里的主键是
 * `Playlist.id`（**String**，TDD 反复强调过）。为一个字段差异硬套会成为负担，
 * 所以这里写一份 20 行的等效逻辑：去重、按页判 hasMore、防重入。
 */
class PlaylistViewModel(
    private val api: AsmrApi,
    private val authStore: AuthStore,
    /**
     * 播放列表收藏变更信号（R24）：详情页加入 / 移出收藏成功后 +1，
     * 这里重取列表刷新卡片上的作品数；没有收藏变化时不重取（保留关页再进不重取）。
     */
    favoriteRevision: StateFlow<Int>,
) : ViewModel() {

    data class UiState(
        val items: List<PlaylistDto> = emptyList(),
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val endReached: Boolean = false,
        val error: ErrorCode? = null,
        val loadMoreError: ErrorCode? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val seen = HashSet<String>()
    private var page = 0
    private var total = 0
    private var loading = false
    private var job: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            // drop(1)：跳过当前值（首次数据由上面的 refresh() 取），只响应之后的收藏变更
            favoriteRevision.drop(1).collect { refresh() }
        }
    }

    fun refresh() {
        job?.cancel()
        seen.clear()
        page = 0
        total = 0
        loading = false
        _state.value = UiState(loading = true)
        job = viewModelScope.launch { load(reset = true) }
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || current.loadingMore || current.endReached) return
        if (total > 0 && page * AsmrApi.PAGE_SIZE >= total) {
            _state.update { it.copy(endReached = true) }
            return
        }
        _state.update { it.copy(loadingMore = true, loadMoreError = null) }
        job = viewModelScope.launch { load(reset = false) }
    }

    private suspend fun load(reset: Boolean) {
        if (loading) return
        loading = true
        try {
            // 播放列表要鉴权：先把凭据读进内存
            authStore.ensureLoaded()
            val response = api.playlists(page = page + 1)
            val received = response.playlists.orEmpty()
            val added = PlaylistPaging.mergePage(seen, received)
            page += 1
            response.pagination?.totalCount?.takeIf { it > 0 }?.let { total = it }

            _state.update {
                it.copy(
                    items = it.items + added,
                    loading = false,
                    loadingMore = false,
                    error = null,
                    endReached = !hasMore(received.size),
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "playlists ${if (reset) "first page" else "loadMore"} failed", e)
            val error = ErrorMapper.of(e)
            _state.update {
                if (reset) {
                    it.copy(loading = false, error = error)
                } else {
                    // 翻页失败保留已有列表
                    it.copy(loadingMore = false, loadMoreError = error)
                }
            }
        } finally {
            loading = false
        }
    }

    private fun hasMore(received: Int): Boolean =
        PlaylistPaging.hasMore(page = page, totalCount = total, received = received)

    companion object {
        private const val TAG = "Playlist"

        fun factory(
            api: AsmrApi,
            authStore: AuthStore,
            favoriteRevision: StateFlow<Int>,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { PlaylistViewModel(api, authStore, favoriteRevision) }
        }
    }
}
