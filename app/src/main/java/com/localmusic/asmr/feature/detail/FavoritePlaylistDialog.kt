package com.localmusic.asmr.feature.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.data.remote.dto.PlaylistDto
import com.localmusic.asmr.feature.personal.PlaylistNames
import com.localmusic.asmr.ui.common.BADGE_LOCAL
import com.localmusic.asmr.ui.theme.TEXT_3
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 详情页的「收藏到播放列表」弹窗（R24，decisions/050）。
 *
 * 与网站 `PlaylistDropdownItems` 同一套行为：
 * - 列表 = 我的播放列表（`get-work-exist-status-in-my-playlists`，带 `exist`），系统列表名走
 *   [PlaylistNames] 翻成中文，作品数复用 `personal_works_count`；
 * - 已收藏的行尾显示绿色 ✓（复用现有绿色 [BADGE_LOCAL]，不另造第二种绿）；
 * - 点某一项 = 加入 / 移出（由 ViewModel 乐观更新 + 失败回滚），弹窗**保持打开**可连续点；
 * - 触底自动加载下一页；空 / 首屏失败 / 翻页失败各有对应状态。
 */
@Composable
internal fun FavoritePlaylistDialog(
    state: FavoritePlaylistsUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onToggle: (PlaylistDto) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.favorite_dialog_title), fontSize = 15.sp) },
        text = {
            val error = state.error
            when {
                state.loading && state.items.isEmpty() -> Box(
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }

                error != null && state.items.isEmpty() -> Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(ErrorMessages.resOf(error)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.5.sp,
                    )
                    TextButton(onClick = onRetry) {
                        Text(text = stringResource(R.string.online_retry), fontSize = 12.sp)
                    }
                }

                state.items.isEmpty() -> Text(
                    text = stringResource(R.string.favorite_dialog_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.5.sp,
                )

                else -> PlaylistList(state = state, onLoadMore = onLoadMore, onToggle = onToggle)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.favorite_dialog_done), fontSize = 12.sp)
            }
        },
    )
}

@Composable
private fun PlaylistList(
    state: FavoritePlaylistsUiState,
    onLoadMore: () -> Unit,
    onToggle: (PlaylistDto) -> Unit,
) {
    val listState = rememberLazyListState()
    // LaunchedEffect 的 key 不变就不会重启，闭包必须读最新状态（同 WorksFeedList 的教训）
    val latest by rememberUpdatedState(state)
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                val total = latest.items.size
                if (total > 0 && lastVisible >= total - 2) onLoadMore()
            }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
    ) {
        items(state.items, key = { it.id ?: it.name.orEmpty() }) { playlist ->
            val id = playlist.id
            FavoritePlaylistRow(
                playlist = playlist,
                pending = id != null && id in state.pendingIds,
                onClick = { onToggle(playlist) },
            )
        }
        item {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.loadingMore -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )

                    state.loadMoreError != null -> TextButton(onClick = onLoadMore) {
                        Text(
                            text = stringResource(R.string.online_retry),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                        )
                    }

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun FavoritePlaylistRow(
    playlist: PlaylistDto,
    pending: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            // 写请求未返回前不接受同一项再次点击，乐观计数回滚才准确
            .clickable(enabled = !pending, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = PlaylistNames.resOf(playlist.name)?.let { stringResource(it) }
                    ?: playlist.name.orEmpty(),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 13.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.personal_works_count, playlist.works_count),
                color = TEXT_3,
                fontSize = 11.sp,
            )
        }
        Spacer(Modifier.size(8.dp))
        if (playlist.exist == true) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = stringResource(R.string.favorite_checked),
                tint = BADGE_LOCAL,
                modifier = Modifier.size(22.dp),
            )
        } else {
            // 占位：未收藏行与已收藏行的文字右边界保持一致
            Spacer(Modifier.size(22.dp))
        }
    }
}
