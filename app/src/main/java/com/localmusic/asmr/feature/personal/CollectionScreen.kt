package com.localmusic.asmr.feature.personal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.data.remote.ReviewFilter
import com.localmusic.asmr.data.download.DownloadStatus
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.feature.feed.WorksFeedList
import com.localmusic.asmr.feature.feed.WorksFeedViewModel
import com.localmusic.asmr.ui.common.OverlayTopBar
import com.localmusic.asmr.ui.common.blockTouchesBelow
import com.localmusic.asmr.ui.common.standaloneLayer
import com.localmusic.asmr.ui.common.collectionLabel

/**
 * 我的收藏（PRD FR-A4，**单列表**）。
 *
 * 2026-11-01 用户口径变更：不再做页内两个 tab，显示哪一类由设置页的选项决定
 * （默认「我的进度」，见 `ReviewFilter`）。好处是**一次进入只打一次接口**。
 *
 * 列表与标签内作品流共用 [WorksFeedList]，卡片由 `ui/common/WorkCard` 提供，
 * 三处样式不会再各自漂移。
 */
@Composable
internal fun CollectionScreen(
    viewModel: WorksFeedViewModel,
    /** 当前显示的是哪一档：标题要带上它，否则用户不知道自己在「我的进度」还是「我的评价」 */
    filter: ReviewFilter,
    expired: Boolean,
    onClose: () -> Unit,
    onOpenDetail: (WorkDto) -> Unit,
    bottomBar: (@Composable () -> Unit)? = null,
    /** 三态角标（S7）：收藏页也是"作品卡片"，同样要看得出下没下过 */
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
        OverlayTopBar(
            title = stringResource(R.string.personal_collection_title, collectionLabel(filter)),
            onBack = onClose,
        )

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
