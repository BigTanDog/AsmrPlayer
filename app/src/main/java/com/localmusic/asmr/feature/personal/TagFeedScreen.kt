package com.localmusic.asmr.feature.personal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.data.download.DownloadStatus
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.feature.feed.WorksFeedList
import com.localmusic.asmr.feature.feed.WorksFeedViewModel
import com.localmusic.asmr.ui.common.FeedChipsRow
import com.localmusic.asmr.ui.common.OverlayTopBar
import com.localmusic.asmr.ui.common.PersonalEntries
import com.localmusic.asmr.ui.common.blockTouchesBelow
import com.localmusic.asmr.ui.common.standaloneLayer

/**
 * 标签内作品流（PRD FR-A8）：复用在线作品流的列表与卡片，多一条上下文条。
 *
 * **✕ 只清标签、不关页面**（`tagName` 变 null，列表就地换成普通作品流并重置分页）。
 * 因此页面开关是 `showTagFeed`，与 `tagName` 分开——合成一个的话点 ✕ 页面会直接消失。
 *
 * 标签流页**不放搜索框**：接口没有"标签内搜索"，搜了只会串到全站结果（S8 计划 §3.2 的偏离说明）。
 * chips 行按草稿第 7 屏保留但全部置灰——标签有自己的固定顺序，筛选对它没有意义。
 */
@Composable
internal fun TagFeedScreen(
    viewModel: WorksFeedViewModel,
    tagName: String?,
    expired: Boolean,
    personal: PersonalEntries?,
    onClearTag: () -> Unit,
    onClose: () -> Unit,
    onOpenDetail: (WorkDto) -> Unit,
    bottomBar: (@Composable () -> Unit)? = null,
    statusOf: (WorkDto) -> DownloadStatus = { DownloadStatus.UNKNOWN },
) {
    val state by viewModel.state.collectAsState()

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchesBelow()
            .standaloneLayer()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        // 系统列表的原始名是 `__SYS_PLAYLIST_MARKED` 这种，显示前翻成中文（标题与上下文条共用）
        val displayName = if (tagName.isNullOrBlank()) {
            null
        } else {
            PlaylistNames.resOf(tagName)?.let { stringResource(it) } ?: tagName
        }

        OverlayTopBar(
            title = displayName?.let { stringResource(R.string.personal_playlist_feed_title, it) }
                ?: stringResource(R.string.tab_online),
            onBack = onClose,
        )

        if (!tagName.isNullOrBlank()) {
            // 上下文条：标签名 + ✕（清除标签，回到普通作品流）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.personal_context_label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 10.sp,
                )
                Text(
                    text = displayName.orEmpty(),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .weight(1f),
                )
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onClearTag)
                        .padding(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.personal_clear_tag),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.height(14.dp),
                    )
                }
            }

            FeedChipsRow(
                selectedOrder = 0,
                orderEnabled = false,
                subtitleOnly = false,
                subtitleEnabled = false,
                personal = personal,
                onOrder = {},
                onSubtitle = {},
            )
        }

        WorksFeedList(
            state = state,
            onLoadMore = viewModel::loadMore,
            onRetry = viewModel::refresh,
            onOpenDetail = onOpenDetail,
            modifier = Modifier.weight(1f),
            expired = expired,
            statusOf = statusOf,
        )

        bottomBar?.invoke()
    }
}
