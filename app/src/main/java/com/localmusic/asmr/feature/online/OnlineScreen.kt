package com.localmusic.asmr.feature.online

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.data.download.DownloadStatus
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.ui.common.FeedChipsRow
import com.localmusic.asmr.ui.common.FeedErrorBanner
import com.localmusic.asmr.ui.common.PersonalEntries
import com.localmusic.asmr.ui.common.WorkCard
import com.localmusic.asmr.ui.common.clearFocusOnTapOutside
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

/** 搜索防抖窗口（PRD FR-O7） */
private const val SEARCH_DEBOUNCE_MS = 400L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineScreen(
    viewModel: OnlineViewModel,
    onOpenDetail: (WorkDto) -> Unit,
    modifier: Modifier = Modifier,
    // 登录后才出现的两个入口（未登录传 null → 与今天渲染完全一致，PRD FR-A2）
    personal: PersonalEntries? = null,
    /** 三态角标（S7）：页面从 DownloadIndex 取一次，卡片只查表 */
    statusOf: (WorkDto) -> DownloadStatus = { DownloadStatus.UNKNOWN },
) {
    val state by viewModel.state.collectAsState()
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    // 搜索框的布局坐标：点框外任何地方都交还焦点（R18，见 ui/common/FocusDismiss.kt）
    var searchField by remember { mutableStateOf<LayoutCoordinates?>(null) }

    // 搜索防抖 400ms（PRD FR-O7）：每敲一个字就发请求会直接触发接口限流。
    // 输入原文在 VM 里（R20：换模式要用它重搜，放 UI 会在转屏后丢），这里只负责等手停。
    LaunchedEffect(state.input) {
        delay(SEARCH_DEBOUNCE_MS)
        viewModel.searchNow()
    }

    // 触底加载：必须跟着**滚动位置**走，不能在 LaunchedEffect 的 key 里放 items.size——
    // 那样只在列表尺寸变化时算一次，滚到底时 items.size 没变就再也不会触发。
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                val total = viewModel.state.value.items.size
                if (total > 0 && lastVisible >= total - 3) viewModel.loadMore()
            }
    }

    // 换了一批列表就回到第一条（R22）：换排序 / 换「中文」/ 提交搜索 / 下拉刷新都会让 reloadToken +1。
    // 必须比着"上一次的 token"才滚：首次组合、转屏恢复（rememberLazyListState 是 saveable）、
    // 从详情页返回时 token 没变，否则会把用户正在看的位置冲掉。
    var lastReloadToken by remember { mutableIntStateOf(state.reloadToken) }
    LaunchedEffect(state.reloadToken) {
        if (state.reloadToken != lastReloadToken) {
            lastReloadToken = state.reloadToken
            listState.scrollToItem(0)
        }
    }

    Column(modifier = modifier.fillMaxSize().clearFocusOnTapOutside { searchField }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = state.input,
                onValueChange = viewModel::setInput,
                modifier = Modifier.weight(1f).onGloballyPositioned { searchField = it },
                // 占位随模式变：标签/社团/声优要写清"输入什么"，否则用户只会拿到 0 结果
                placeholder = { Text(stringResource(state.mode.hintRes), fontSize = 12.sp) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                leadingIcon = {
                    // 原来这里是装饰用的放大镜（不可点）；R20 换成可下拉的搜索模式
                    SearchModeSelector(mode = state.mode, onSelect = viewModel::setMode)
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyboard?.hide()
                    viewModel.searchNow()
                }),
            )
            Spacer(Modifier.width(6.dp))
            TextButton(onClick = {
                keyboard?.hide()
                viewModel.searchNow()
            }) {
                Text(stringResource(R.string.online_search_action), fontSize = 12.sp)
            }
            IconButton(onClick = { viewModel.refresh() }) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 排序与筛选（PRD FR-O3 / FR-O6）：一行横向，放不下就滚动，不换行。
        // 搜索态禁用排序：搜索接口的 order 只验证过 dl_count，换别的值等于拿未验证参数打接口
        // （400 会让搜索结果整片空）。宁可灰掉，也不做"点了没反应"的按钮（S5 修复轮 #6）
        // 判据用 query（真正发出去的关键词）：输入框有字但还没到防抖点时，仍算"非搜索态"
        val sortEnabled = state.query.isBlank()
        FeedChipsRow(
            selectedOrder = orderIndex(state.order),
            orderEnabled = sortEnabled,
            subtitleOnly = state.subtitleOnly,
            subtitleEnabled = true,
            personal = personal,
            onOrder = { viewModel.setOrder(orderOf(it)) },
            onSubtitle = viewModel::toggleSubtitleOnly,
            hint = if (sortEnabled) null else stringResource(R.string.online_order_search_locked),
            // R21：热门 / 推荐两档（官方榜单接口），只在在线首页出现
            recommendEnabled = true,
        )

        // 列表已有内容时刷新失败：保留列表，只在顶部提示（PRD FR-O8）
        if (state.error != null && state.items.isNotEmpty()) {
            FeedErrorBanner(error = state.error!!, onRetry = { viewModel.refresh() })
        }

        PullToRefreshBox(
            isRefreshing = state.loading,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            when {
                // R23：没有填写线路时不发请求，直接提示去设置页
                state.noLine -> Box(
                    Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.online_no_line),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }

                state.loading && state.items.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }

                state.error != null && state.items.isEmpty() -> ErrorState(
                    error = state.error!!,
                    onRetry = { viewModel.refresh() },
                )

                state.items.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.online_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                    )
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.items, key = { it.id }) { work ->
                        WorkCard(
                            work = work,
                            onClick = { onOpenDetail(work) },
                            status = statusOf(work),
                        )
                    }
                    item {
                        when {
                            state.loadingMore -> Box(
                                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            state.loadMoreError != null -> Row(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(errorText(state.loadMoreError!!)),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                )
                                TextButton(onClick = { viewModel.loadMore() }) {
                                    Text(stringResource(R.string.online_retry), fontSize = 11.5.sp)
                                }
                            }

                            state.endReached && state.items.isNotEmpty() -> Box(
                                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.online_end),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    fontSize = 10.5.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun errorText(error: ErrorCode): Int = ErrorMessages.resOf(error)

/** chips 行是共用组件（见 `ui/common/FeedChipsRow`），这里只做枚举 ↔ 下标的映射 */
private fun orderIndex(order: OnlineOrder): Int = OnlineOrder.entries.indexOf(order)

private fun orderOf(index: Int): OnlineOrder =
    OnlineOrder.entries.getOrNull(index) ?: OnlineOrder.LATEST

@Composable
private fun ErrorState(error: ErrorCode, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(errorText(error)),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.online_retry), fontSize = 12.sp)
        }
    }
}
