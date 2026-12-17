package com.localmusic.asmr.feature.personal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.data.remote.dto.PlaylistDto
import com.localmusic.asmr.ui.common.OverlayTopBar
import com.localmusic.asmr.ui.common.blockTouchesBelow
import com.localmusic.asmr.ui.common.standaloneLayer
import com.localmusic.asmr.ui.theme.TEXT_3
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 播放列表（网页上叫"标签列表"，PRD FR-A7）。
 *
 * **两列网格**而不是纵向列表：标签名很短、数量可能上百，网格能省一半滚动。
 */
@Composable
internal fun PlaylistScreen(
    viewModel: PlaylistViewModel,
    onClose: () -> Unit,
    onOpenPlaylist: (PlaylistDto) -> Unit,
    bottomBar: (@Composable () -> Unit)? = null,
) {
    val state by viewModel.state.collectAsState()
    val gridState = rememberLazyGridState()

    BackHandler(onBack = onClose)

    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                val total = state.items.size
                if (total > 0 && lastVisible >= total - 4) viewModel.loadMore()
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchesBelow()
            .standaloneLayer()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        OverlayTopBar(title = stringResource(R.string.personal_playlists), onBack = onClose)

        when {
            state.loading && state.items.isEmpty() -> Box(
                Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }

            state.error != null && state.items.isEmpty() -> Box(
                Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(ErrorMessages.resOf(state.error!!)),
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 13.sp,
                    )
                    TextButton(onClick = viewModel::refresh) {
                        Text(stringResource(R.string.online_retry), fontSize = 12.sp)
                    }
                }
            }

            state.items.isEmpty() -> Box(
                Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.personal_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                )
            }

            else -> LazyVerticalGrid(
                // 草稿 .grid2 是 repeat(auto-fill, minmax(150px,1fr))：窄屏 2 列，
                // 到平板/折叠屏宽度自动变 3 列，不是写死的 2 列
                columns = GridCells.Adaptive(minSize = CARD_MIN_WIDTH),
                state = gridState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.items, key = { it.id ?: it.name.orEmpty() }) { playlist ->
                    PlaylistCard(playlist) { onOpenPlaylist(playlist) }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.loadingMore -> CircularProgressIndicator(
                                modifier = Modifier.height(18.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )

                            state.loadMoreError != null -> TextButton(onClick = viewModel::loadMore) {
                                Text(
                                    text = stringResource(R.string.online_retry),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.5.sp,
                                )
                            }

                            state.endReached -> Text(
                                text = stringResource(R.string.online_end),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                fontSize = 10.5.sp,
                            )
                        }
                    }
                }
            }
        }

        bottomBar?.invoke()
    }
}

/**
 * 播放列表卡片（设计稿 `.pc`）：标题 14sp/600、By 11sp、N 个作品 12sp，作品数贴底。
 *
 * **2026-11-02 第三轮（用户："各个框高度不一致，不能只处理前两个"）**：
 * 上一轮只给了 `minHeight = 106dp`，可卡片高度仍然由内容撑开 ——
 * 标题一行 / 两行的卡内容高度不同，行内两张卡就一高一矮，
 * 贴底的作品数也跟着错位（真机截图量出来：同一行 128 / 148 px）。
 *
 * 现在把内容高度**确定化**，而不是继续加 padding 硬撑：
 * 1. 标题固定占 **两行**（`minLines = 2`）——1 行标题也留满两行的位置；
 * 2. By / 作品数都写死 `lineHeight`，行高不再随字体度量浮动；
 * 3. 卡片 `heightIn(min = CARD_HEIGHT)`：内容恒为 106dp ⇒ 每张卡都是 112dp。
 *
 * 结果是**任何一张卡**（不只是前两张）的三行文字 y 坐标都相同，横向也对得齐。
 */
private val CARD_MIN_HEIGHT = 112.dp

/** 草稿 `.grid2` 的 minmax(150px, 1fr)：列宽下限，决定 2 列还是 3 列 */
private val CARD_MIN_WIDTH = 150.dp

/** 标题行高（草稿 `.pc .t` line-height 1.4 × 14sp） */
private val CARD_TITLE_LINE = 19.sp

@Composable
private fun PlaylistCard(playlist: PlaylistDto, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CARD_MIN_HEIGHT)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 15.dp),
    ) {
        Text(
            text = PlaylistNames.resOf(playlist.name)?.let { stringResource(it) } ?: playlist.name.orEmpty(),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = CARD_TITLE_LINE,
            // 关键：1 行标题也占满两行，行内所有卡的后续行才对得齐
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(7.dp))
        Text(
            text = stringResource(R.string.personal_by, playlist.user_name.orEmpty()),
            color = TEXT_3,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // 贴底：卡片等高 + 这一行 auto margin，作品数才会横向对齐
        Spacer(Modifier.weight(1f))
        Text(
            text = stringResource(R.string.personal_works_count, playlist.works_count),
            color = TEXT_3,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
        )
    }
}
