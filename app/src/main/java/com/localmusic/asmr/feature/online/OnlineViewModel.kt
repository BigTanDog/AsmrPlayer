package com.localmusic.asmr.feature.online

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMapper
import com.localmusic.asmr.data.remote.RemoteModule
import com.localmusic.asmr.data.remote.WorkFeed
import com.localmusic.asmr.data.remote.dto.RecommenderRequest
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.data.remote.dto.WorksResponse
import com.localmusic.asmr.data.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 作品流排序（PRD FR-O3）。
 *
 * **只放接口已验证过的取值**：`order=updated_at` 会被判 400（HANDOVER 踩坑 4），
 * 所以新增一个枚举值前必须先在真机上看到 200。
 */
enum class OnlineOrder(val order: String?) {
    LATEST("release"),
    HOT("dl_count"),
    RATED("rate_average_2dp"),

    /**
     * 官方「热门作品」榜（R21）：`POST /api/recommender/popular`，**不是** `?order=` 的一种。
     *
     * 与上面三档的区别：那三档是"给全站作品换个排序"，这两档是**站点自己的榜单**，
     * 服务端只给前 100 条（`totalCount` 封顶），所以滚到底就是到底，不是加载失败。
     */
    POPULAR(null),

    /**
     * 官方「为你推荐」（R21）：`POST /api/recommender/recommend-for-user`，要 `recommenderUuid`。
     *
     * 2026-11-21 实测两种结果都是真实的：PC 匿名用随机 uuid 打，返回的与热门**完全相同**；
     * 而 App 内（同一 uuid、已登录）拿到的是**另一批**顺序——服务端会结合账号历史。
     * 见 `decisions/047`。
     */
    RECOMMEND(null),
}

data class OnlineUiState(
    val items: List<WorkDto> = emptyList(),
    /** 初始为 true：等 DataStore 里的线路恢复完再决定"拉列表"还是"显示未配置空态" */
    val loading: Boolean = true,
    /** R23：还没在设置里填写线路——整屏空态提示，且不发起任何网络请求 */
    val noLine: Boolean = false,
    val loadingMore: Boolean = false,
    /** 输入框里的原文。**不带** `$tag:` 之类的前缀（R20，见 `SearchMode`） */
    val input: String = "",
    /**
     * 实际发给 `/api/search/{keyword}` 的关键词，空串 = 作品流。
     *
     * 与 [input] 分开是为了让输入框只显示用户打的字；包前缀只发生在发请求前
     * （`SearchMode.toQuery`）。
     */
    val query: String = "",
    val mode: SearchMode = SearchMode.KEYWORD,
    val order: OnlineOrder = OnlineOrder.LATEST,
    /** `subtitle=1`：仅中文字幕（FR-O6） */
    val subtitleOnly: Boolean = false,
    val endReached: Boolean = false,
    /** 首屏错误：列表为空时整屏展示 */
    val error: ErrorCode? = null,
    /** 翻页错误：列表还在，底部给一行"加载失败，点击重试" */
    val loadMoreError: ErrorCode? = null,
    /**
     * 「这是一批新的列表了」的序号（R22）：每次 [OnlineViewModel.reload] +1。
     *
     * 换排序 / 换「中文」/ 提交搜索 / 下拉刷新都会换列表，页面的滚动位置必须回到第一条——
     * 用户看不到"新标签最上面的作品"就等于每次都要手动往上滑。
     * 判据放在 `reload()` 里而不是 UI 侧拼字段：刷新入口有四个，漏一个就退回旧行为；
     * 只追加不改列表的 `loadMore` 不经过 `reload`，所以翻页不会回顶。
     */
    val reloadToken: Int = 0,
)

class OnlineViewModel(
    private val remote: RemoteModule,
    private val settings: SettingsStore,
) : ViewModel() {

    private val api = remote.api
    private val feed = WorkFeed()

    private val _state = MutableStateFlow(OnlineUiState())
    val state: StateFlow<OnlineUiState> = _state.asStateFlow()

    private var firstPageJob: Job? = null
    private var loadMoreJob: Job? = null

    /**
     * 每次 `reset` 自增。在途请求回来后对不上就丢弃，**不能**只靠 `WorkFeed` 的 generation：
     * 它丢弃旧结果时返回空列表，调用方若拿空列表去写 `endReached`，就会把无限滚动判死（R15）。
     */
    private var generation = 0

    init {
        // 线路状态由 AppContainer 的单一 collector 从 DataStore 恢复后驱动（R23）：
        // - 还没恢复完（lineReady=false）：保持加载态，不发请求；
        // - 恢复完但没有线路：显示空态提示，绝不发请求；
        // - 有线路（含在设置里改线路后）：自动拉取 / 刷新列表。
        viewModelScope.launch {
            combine(remote.lineReady, remote.router.currentHost) { ready, host ->
                if (ready) host else null
            }
                .distinctUntilChanged()
                .collect { host ->
                    when {
                        host == null -> Unit
                        host.isBlank() -> showNoLine()
                        else -> {
                            _state.update { it.copy(noLine = false) }
                            refresh()
                        }
                    }
                }
        }
    }

    /** 没有配置线路：清空列表并进入空态；取消所有在途请求，不碰网络 */
    private fun showNoLine() {
        generation++
        firstPageJob?.cancel()
        loadMoreJob?.cancel()
        loadMoreJob = null
        feed.reset()
        _state.update {
            it.copy(
                items = emptyList(),
                loading = false,
                loadingMore = false,
                noLine = true,
                error = null,
                loadMoreError = null,
                endReached = false,
            )
        }
    }

    /** 下拉刷新 / 重试：失败时保留已有列表（PRD FR-O8） */
    fun refresh() = reload(keepItems = true)

    /**
     * @param keepItems 同条件重取时保留旧列表，失败也不会把用户正在看的内容清空；
     *   换关键词 / 排序 / 筛选时必须为 false，否则新条件下会短暂显示旧结果。
     */
    private fun reload(keepItems: Boolean) {
        // 没有线路时不发任何请求（搜索 / 排序 / 刷新入口都走这里）
        if (_state.value.noLine) {
            _state.update { it.copy(loading = false, loadingMore = false) }
            return
        }
        val keyword = _state.value.query
        generation++
        // 先 reset 再取消在途请求：WorkFeed 的 generation 会丢弃旧结果，
        // 但取消更干脆，避免白白占着限流队列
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
                // R22：一次 reload = 一批新列表，页面据此把滚动位置送回第一项
                reloadToken = it.reloadToken + 1,
            )
        }
        val gen = generation
        firstPageJob = viewModelScope.launch { loadFirstPage(keyword, gen) }
    }

    /** 输入框变化：只改原文，发请求交给防抖那一路（`searchNow`） */
    fun setInput(text: String) = _state.update { it.copy(input = text) }

    /**
     * 防抖到期 / 点「搜索」/ IME 搜索键都走这里（R20）。
     *
     * 把输入原文按当前模式包成 [OnlineUiState.query]，**只有真的变了才重取**——
     * 否则每敲一个字都会 reset 一次分页，翻页结果被反复丢掉。
     */
    fun searchNow() {
        val current = _state.value
        val query = current.mode.toQuery(current.input)
        if (query == current.query) return
        _state.update { it.copy(query = query) }
        reload(keepItems = false)
    }

    /** 换搜索模式：按当前输入立刻重搜一次（输入为空时 query 仍是空串，等于不动） */
    fun setMode(mode: SearchMode) {
        if (_state.value.mode == mode) return
        _state.update { it.copy(mode = mode) }
        searchNow()
    }

    /** 排序切换（FR-O3）：换了排序就等于换了一个列表，必须 reset 分页 */
    fun setOrder(order: OnlineOrder) {
        if (_state.value.order == order) return
        _state.update { it.copy(order = order) }
        reload(keepItems = false)
    }

    /** 仅中文字幕（FR-O6）：走接口的 `subtitle=1`，不是本地过滤 */
    fun toggleSubtitleOnly() {
        _state.update { it.copy(subtitleOnly = !it.subtitleOnly) }
        reload(keepItems = false)
    }

    fun loadMore() {
        val current = _state.value
        if (current.noLine) return
        if (current.loading || current.loadingMore || current.endReached) return
        if (!feed.hasMore) {
            _state.update { it.copy(endReached = true) }
            return
        }
        val gen = generation
        val keyword = current.query
        _state.update { it.copy(loadingMore = true, loadMoreError = null) }
        loadMoreJob = viewModelScope.launch {
            try {
                feed.loadMore { page -> fetch(page, keyword) }
                // 刷新已经把这批结果丢掉：不能再拿旧快照覆盖新列表，更不能写 endReached
                if (gen != generation) return@launch
                _state.update {
                    it.copy(
                        items = feed.snapshot(),
                        loadingMore = false,
                        // 只按分页器判断到底；去重后 added 为空不等于没有下一页
                        endReached = !feed.hasMore,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                Log.e(TAG, "loadMore failed", e)
                // 保留已有列表：翻页失败不该把用户已经看到的内容清空
                _state.update { it.copy(loadingMore = false, loadMoreError = errorOf(e)) }
            }
        }
    }

    private suspend fun loadFirstPage(keyword: String, gen: Int) {
        try {
            feed.loadMore { page -> fetch(page, keyword) }
            if (gen != generation) return
            _state.update {
                it.copy(
                    items = feed.snapshot(),
                    loading = false,
                    endReached = !feed.hasMore,
                    error = null,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (gen != generation) return
            Log.e(TAG, "first page failed", e)
            // keepItems=true 时 items 还在，界面顶部给错误条 + 重试（PRD FR-O8）
            _state.update { it.copy(loading = false, error = errorOf(e)) }
        }
    }

    /**
     * 搜索接口的 `order` 固定 `dl_count`：TDD §4.1 只对 search 验证过这个值，
     * 换成作品流的三档排序等于拿未验证的参数去打接口（400 会让搜索结果整片空）。
     *
     * R21 起多两个"榜单"来源（热门 / 为推荐），它们走 `POST api/recommender/popular` 与
     * `recommend-for-user`，与 `?order=` 无关；搜索态下仍然一律走搜索接口
     * （榜单是这个页面的默认列表，不是搜索范围）。
     */
    private suspend fun fetch(page: Int, keyword: String): WorksResponse {
        val subtitle = if (_state.value.subtitleOnly) 1 else 0
        if (keyword.isNotBlank()) {
            return api.search(keyword = keyword, page = page, subtitle = subtitle)
        }
        return when (val feed = _state.value.order) {
            OnlineOrder.POPULAR -> api.popular(
                RecommenderRequest(page = page, subtitle = subtitle),
            )

            OnlineOrder.RECOMMEND -> api.recommendForUser(
                RecommenderRequest(page = page, subtitle = subtitle, recommenderUuid = uuid()),
            )

            else -> api.works(page = page, order = feed.order.orEmpty(), subtitle = subtitle)
        }
    }

    /** 推荐接口的客户端标识：第一次用到才生成，之后缓存住（不必每页都读一次 DataStore） */
    private var cachedRecommenderUuid: String? = null

    private suspend fun uuid(): String =
        cachedRecommenderUuid ?: settings.recommenderUuid().also { cachedRecommenderUuid = it }

    /** 状态码语义统一在 `ErrorMapper` 里判，此处不再各写一份 */
    private fun errorOf(e: Exception): ErrorCode = ErrorMapper.of(e)

    companion object {
        private const val TAG = "Online"
        fun factory(remote: RemoteModule, settings: SettingsStore): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { OnlineViewModel(remote, settings) }
            }
    }
}
