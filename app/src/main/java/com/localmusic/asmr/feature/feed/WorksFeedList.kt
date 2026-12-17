package com.localmusic.asmr.feature.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.snapshotFlow
import com.localmusic.asmr.R
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.data.download.DownloadStatus
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.ui.common.FeedErrorBanner
import com.localmusic.asmr.ui.common.WorkCard
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 作品流列表 UI：收藏、标签内作品流共用（在线页有自己的搜索行，列表部分也调这里）。
 *
 * 三个状态必须分得开，否则用户看到的永远是"一片空白"：
 * 首屏加载中 / 首屏失败（整屏 + 重试）/ 加载好了但 0 条（空态）。
 *
 * [expired] 是"登录已失效"提示条：**只加一行提示，不清列表、不跳页面**
 * （用户正看着的东西不该突然消失，S8 计划 §3.6）。
 */
@Composable
internal fun WorksFeedList(
    state: WorksFeedViewModel.UiState,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenDetail: (WorkDto) -> Unit,
    modifier: Modifier = Modifier,
    expired: Boolean = false,
    /** 三态角标查表：由页面从 DownloadIndex 的 StateFlow 里取，卡片只查表不扫盘（S7） */
    statusOf: (WorkDto) -> DownloadStatus = { DownloadStatus.UNKNOWN },
) {
    val listState = rememberLazyListState()

    // ⚠️ `state` 是**值参数**：`LaunchedEffect(listState)` 的 key 不变就不会重启，
    // 闭包会一直持有**首次组合**那一份 state —— 那时还在 loading、items 是空的，
    // 于是 total 恒为 0，`onLoadMore()` 一次都不会触发（列表永远停在第一页 20 条）。
    // 必须用 rememberUpdatedState 读"当前"那一份；原 `OnlineScreen` 用的是
    // `viewModel.state.value`（活引用）所以没这个问题，搬家时最容易踩的就是这里。
    val latestState by rememberUpdatedState(state)

    // 触底加载：跟着**滚动位置**走，不能拿 items.size 当 key（滚到底时 size 没变就再也不触发）
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                val total = latestState.items.size
                if (total > 0 && lastVisible >= total - 3) onLoadMore()
            }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (expired) {
            SessionExpiredBanner()
        }

        // 列表已有内容时刷新失败：保留列表，只在顶部提示（PRD FR-O8）
        if (state.error != null && state.items.isNotEmpty()) {
            FeedErrorBanner(error = state.error!!, onRetry = onRetry)
        }

        when {
            state.loading && state.items.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }

            state.error != null && state.items.isEmpty() -> ErrorState(error = state.error, onRetry = onRetry)

            state.items.isEmpty() -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.personal_empty),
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
                    // 状态标签完全由数据决定：`progress` 为空就不显示（用空值兜，不靠页面传开关）
                    WorkCard(
                        work = work,
                        onClick = { onOpenDetail(work) },
                        badge = progressBadge(work.progress),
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
                                text = stringResource(ErrorMessages.resOf(state.loadMoreError)),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                            )
                            TextButton(onClick = onLoadMore) {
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

/**
 * 「在听 / 已听」灰色小标签（PRD §6.3：账号状态一律灰，不占绿/黄）。
 *
 * `progress` 的真实取值集合是待验证项（S8 的 S-4）。已知的英文取值翻成中文，
 * **认不出来的原样显示**——比"什么都不显示"强，也比"猜一个中文"诚实。
 * 绝不把它当秒数解析（TDD §6.9.8）。
 */
@Composable
private fun progressBadge(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    if (value.isEmpty()) return null
    return when (value.lowercase()) {
        "marked" -> stringResource(R.string.personal_status_marked)
        "listening" -> stringResource(R.string.personal_status_listening)
        "listened" -> stringResource(R.string.personal_status_listened)
        // 认不出来就不显示：宁可不带标签，也不要把英文枚举值甩到界面上
        else -> null
    }
}

@Composable
private fun SessionExpiredBanner() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = stringResource(R.string.account_session_expired),
            color = MaterialTheme.colorScheme.error,
            fontSize = 11.sp,
        )
    }
}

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
            text = stringResource(ErrorMessages.resOf(error)),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.online_retry), fontSize = 12.sp)
        }
    }
}
