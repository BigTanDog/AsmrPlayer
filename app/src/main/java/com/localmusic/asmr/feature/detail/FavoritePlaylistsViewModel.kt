package com.localmusic.asmr.feature.detail

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMapper
import com.localmusic.asmr.data.auth.AuthState
import com.localmusic.asmr.data.auth.AuthStore
import com.localmusic.asmr.data.remote.AsmrApi
import com.localmusic.asmr.data.remote.dto.PlaylistDto
import com.localmusic.asmr.data.remote.dto.PlaylistWorksRequest
import com.localmusic.asmr.feature.personal.PlaylistPaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

/** 收藏操作的一次性提示（Toast）；界面消费后调用 [FavoritePlaylistsViewModel.consumeNotice] */
sealed interface FavoriteNotice {
    /** 收藏 / 取消成功；[playlistName] 是接口原名（系统列表是 `__SYS_PLAYLIST_*`，界面要翻译） */
    data class Changed(val playlistName: String?, val added: Boolean) : FavoriteNotice

    /** 写接口失败（已回滚） */
    data class Failed(val error: ErrorCode) : FavoriteNotice
}

data class FavoritePlaylistsUiState(
    val loggedIn: Boolean = false,
    val items: List<PlaylistDto> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: ErrorCode? = null,
    val loadMoreError: ErrorCode? = null,
    /** 正在等写接口返回的列表 id：请求期间不接受同一项的再次点击，回滚计数才准确 */
    val pendingIds: Set<String> = emptySet(),
    val dialogOpen: Boolean = false,
    val notice: FavoriteNotice? = null,
) {
    /** 爱心实心判据：作品存在于任意一个播放列表（2026-12-18 用户口径） */
    val favorited: Boolean get() = FavoritePlaylistsRules.anyFavorited(items)
}

/**
 * 详情页的「收藏到播放列表」（R24）。
 *
 * 数据来源是网站弹窗同款接口 `get-work-exist-status-in-my-playlists`（带 `exist`），
 * 每次进详情从接口读，**不落本地持久化**——账号里是什么状态就显示什么状态，
 * 不做「本地假收藏」。写接口只有加入 / 移出一个已有列表，不新建 / 编辑 / 删除列表。
 *
 * 行为与网站 `PlaylistDropdownItems` 对齐：
 * 1. 点某一项先乐观改 `exist` 与 `works_count`±1，再发请求；失败回滚并提示。
 * 2. 弹窗保持打开，可连续勾选多个列表；成功后通过 [onChanged] 通知其它页面刷新
 *    （`AppContainer.notifyFavoritesChanged` → 播放列表页与标签流）。
 *
 * 登录态直接看 `AuthStore.state`（与 `AccountViewModel` 同一纪律，不另存副本）：
 * 未登录 / 已失效时清空数据并关闭弹窗；切换登录态用 [epoch] 丢弃在途旧响应。
 */
class FavoritePlaylistsViewModel(
    private val api: AsmrApi,
    private val authStore: AuthStore,
    private val workId: Long,
    private val onChanged: () -> Unit,
) : ViewModel() {

    private val _state = MutableStateFlow(FavoritePlaylistsUiState())
    val state: StateFlow<FavoritePlaylistsUiState> = _state.asStateFlow()

    private val seen = HashSet<String>()
    private var page = 0
    private var total = 0
    private var job: Job? = null
    private var epoch = 0

    init {
        if (workId > 0L) {
            viewModelScope.launch {
                authStore.state.collect { auth ->
                    val loggedIn = auth is AuthState.LoggedIn
                    if (!loggedIn) {
                        epoch++
                        job?.cancel()
                        job = null
                        _state.value = FavoritePlaylistsUiState(loggedIn = false)
                    } else if (!_state.value.loggedIn) {
                        _state.value = FavoritePlaylistsUiState(loggedIn = true, loading = true)
                        startFirstPage()
                    }
                }
            }
        }
    }

    /** 首屏失败后的重试；也用于登录态刚变为已登录时的首次加载 */
    fun retry() {
        if (!_state.value.loggedIn) return
        _state.update {
            it.copy(
                items = emptyList(),
                loading = true,
                loadingMore = false,
                endReached = false,
                error = null,
                loadMoreError = null,
            )
        }
        startFirstPage()
    }

    private fun startFirstPage() {
        epoch++
        job?.cancel()
        seen.clear()
        page = 0
        total = 0
        val gen = epoch
        job = viewModelScope.launch { load(reset = true, gen = gen) }
    }

    fun loadMore() {
        val current = _state.value
        if (!current.loggedIn || current.loading || current.loadingMore || current.endReached) return
        if (total > 0 && page * AsmrApi.PAGE_SIZE >= total) {
            _state.update { it.copy(endReached = true) }
            return
        }
        _state.update { it.copy(loadingMore = true, loadMoreError = null) }
        val gen = epoch
        job = viewModelScope.launch { load(reset = false, gen = gen) }
    }

    private suspend fun load(reset: Boolean, gen: Int) {
        try {
            val response = api.workPlaylistStatus(workId = workId, page = if (reset) 1 else page + 1)
            if (gen != epoch) return
            val received = response.playlists.orEmpty()
            val added = PlaylistPaging.mergePage(seen, received)
            page = if (reset) 1 else page + 1
            response.pagination?.totalCount?.takeIf { it > 0 }?.let { total = it }
            val more = PlaylistPaging.hasMore(page = page, totalCount = total, received = received.size)
            _state.update {
                it.copy(
                    items = if (reset) added else it.items + added,
                    loading = false,
                    loadingMore = false,
                    endReached = !more,
                    error = null,
                    loadMoreError = null,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (gen != epoch) return
            Log.e(TAG, "work($workId) playlists failed (reset=$reset)", e)
            val error = ErrorMapper.of(e)
            _state.update {
                if (reset) it.copy(loading = false, error = error)
                else it.copy(loadingMore = false, loadMoreError = error)
            }
        }
    }

    fun openDialog() {
        if (!_state.value.loggedIn) return
        _state.update { it.copy(dialogOpen = true) }
    }

    fun closeDialog() {
        _state.update { it.copy(dialogOpen = false) }
    }

    /**
     * 点弹窗里的某一项：未收藏 → 加入，已收藏 → 移出。
     *
     * 乐观更新；接口返回非 2xx 时抛 [HttpException] 走统一回滚。
     * 同一列表的请求未返回前忽略再次点击（`pendingIds`），避免计数来回加减不准确。
     */
    fun toggle(item: PlaylistDto) {
        val id = item.id?.takeIf { it.isNotBlank() } ?: return
        val snapshot = _state.value
        if (!snapshot.loggedIn || id in snapshot.pendingIds) return
        val current = snapshot.items.firstOrNull { it.id == id } ?: return
        val add = FavoritePlaylistsRules.nextExist(current)
        val gen = epoch
        _state.update {
            it.copy(
                items = FavoritePlaylistsRules.applyExist(it.items, id, add),
                pendingIds = it.pendingIds + id,
            )
        }
        viewModelScope.launch {
            try {
                val body = PlaylistWorksRequest(id = id, works = listOf(workId))
                val response = if (add) api.addWorksToPlaylist(body) else api.removeWorksFromPlaylist(body)
                if (!response.isSuccessful) throw HttpException(response)
                if (gen != epoch) return@launch
                _state.update {
                    it.copy(
                        pendingIds = it.pendingIds - id,
                        notice = FavoriteNotice.Changed(current.name, add),
                    )
                }
                onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != epoch) return@launch
                Log.e(TAG, "toggle playlist $id failed (add=$add)", e)
                _state.update {
                    it.copy(
                        items = FavoritePlaylistsRules.applyExist(it.items, id, !add),
                        pendingIds = it.pendingIds - id,
                        notice = FavoriteNotice.Failed(ErrorMapper.of(e)),
                    )
                }
            }
        }
    }

    fun consumeNotice() {
        _state.update { it.copy(notice = null) }
    }

    companion object {
        private const val TAG = "FavoritePlaylists"

        fun factory(
            api: AsmrApi,
            authStore: AuthStore,
            workId: Long,
            onChanged: () -> Unit,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { FavoritePlaylistsViewModel(api, authStore, workId, onChanged) }
        }
    }
}
