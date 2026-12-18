package com.localmusic.asmr.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.localmusic.asmr.data.remote.ReviewFilter
import com.localmusic.asmr.data.download.DownloadStatus
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.di.AppContainer
import com.localmusic.asmr.feature.feed.FeedSource
import com.localmusic.asmr.feature.feed.WorksFeedViewModel
import com.localmusic.asmr.feature.personal.CollectionScreen
import com.localmusic.asmr.feature.personal.PlaylistScreen
import com.localmusic.asmr.feature.personal.PlaylistViewModel
import com.localmusic.asmr.feature.personal.TagFeedScreen
import com.localmusic.asmr.ui.common.PersonalEntries

/**
 * 个人内容的三页（收藏 / 播放列表 / 标签流）的装配。
 *
 * 从 `ShellScreen` 里拆出来的：那边已经 425 行，超过 AGENTS §4 的 400 行软线，
 * 而这三块又是"建 ViewModel + 传回调"的重复噪声，留在主容器里会继续膨胀。
 *
 * **ViewModel 的 key 是固定的**（`feed-review` / `feed-tag` / 单例的 playlist），
 * 换档、点 ✕ 都走 `setSource()` 而不是换 key —— 换 key 会在 Activity 的 ViewModelStore
 * 里留下永不回收的旧实例。
 */
@Composable
internal fun CollectionPage(
    container: AppContainer,
    filter: ReviewFilter,
    expired: Boolean,
    onClose: () -> Unit,
    onOpenDetail: (WorkDto) -> Unit,
    bottomBar: (@Composable () -> Unit)?,
    statusOf: (WorkDto) -> DownloadStatus = { DownloadStatus.UNKNOWN },
) {
    val feedViewModel: WorksFeedViewModel = viewModel(
        key = "feed-review",
        factory = WorksFeedViewModel.factory(
            api = container.remote.api,
            authStore = container.authStore,
            initialSource = FeedSource.Review(filter),
            favoriteRevision = container.favoriteRevision,
        ),
    )
    // 设置里换了档位：切数据源并重取（首次组合是同一个源，setSource 内部会 no-op）
    LaunchedEffect(filter) { feedViewModel.setSource(FeedSource.Review(filter)) }

    CollectionScreen(
        viewModel = feedViewModel,
        filter = filter,
        expired = expired,
        onClose = onClose,
        onOpenDetail = onOpenDetail,
        bottomBar = bottomBar,
        statusOf = statusOf,
    )
}

@Composable
internal fun PlaylistsPage(
    container: AppContainer,
    onClose: () -> Unit,
    onOpenTag: (id: String, name: String?) -> Unit,
    bottomBar: (@Composable () -> Unit)?,
) {
    val playlistViewModel: PlaylistViewModel = viewModel(
        factory = PlaylistViewModel.factory(
            api = container.remote.api,
            authStore = container.authStore,
            favoriteRevision = container.favoriteRevision,
        ),
    )
    PlaylistScreen(
        viewModel = playlistViewModel,
        onClose = onClose,
        onOpenPlaylist = { playlist ->
            playlist.id?.let { onOpenTag(it, playlist.name) }
        },
        bottomBar = bottomBar,
    )
}

@Composable
internal fun TagFeedPage(
    container: AppContainer,
    tagId: String?,
    tagName: String?,
    expired: Boolean,
    personal: PersonalEntries?,
    onClearTag: () -> Unit,
    onClose: () -> Unit,
    onOpenDetail: (WorkDto) -> Unit,
    bottomBar: (@Composable () -> Unit)?,
    statusOf: (WorkDto) -> DownloadStatus = { DownloadStatus.UNKNOWN },
) {
    // tagId 为空 = 用户点了上下文条的 ✕：数据源换成普通作品流，页面留着
    val source = tagId?.let { FeedSource.Playlist(it) } ?: FeedSource.Works
    val tagViewModel: WorksFeedViewModel = viewModel(
        key = "feed-tag",
        factory = WorksFeedViewModel.factory(
            api = container.remote.api,
            authStore = container.authStore,
            initialSource = source,
            favoriteRevision = container.favoriteRevision,
        ),
    )
    LaunchedEffect(source) { tagViewModel.setSource(source) }

    TagFeedScreen(
        viewModel = tagViewModel,
        tagName = tagName,
        expired = expired,
        personal = personal,
        onClearTag = onClearTag,
        onClose = onClose,
        onOpenDetail = onOpenDetail,
        bottomBar = bottomBar,
        statusOf = statusOf,
    )
}
