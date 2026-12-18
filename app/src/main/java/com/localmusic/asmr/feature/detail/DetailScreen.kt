package com.localmusic.asmr.feature.detail

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.localmusic.asmr.R
import com.localmusic.asmr.appContainer
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.data.remote.NoSeFilter
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.feature.image.ImageRef
import com.localmusic.asmr.feature.personal.PlaylistNames
import com.localmusic.asmr.data.download.DownloadStatus
import com.localmusic.asmr.playback.PlaybackIds
import com.localmusic.asmr.ui.common.DownloadBadge
import com.localmusic.asmr.ui.common.WorkCard
import com.localmusic.asmr.ui.common.blockTouchesBelow
import com.localmusic.asmr.ui.theme.TEXT_3

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    onClose: () -> Unit,
    onPlay: (FlatTrack) -> Unit,
    /** 字幕行有对应音频：起播后直接打开歌词页（FR-D6a）；默认与普通点播一致 */
    onPlayLyrics: (FlatTrack) -> Unit = onPlay,
    /**
     * 点图片格子：把整批图片交出去（S7 查看器）。
     * 批次 = 当前作品的全部图片，不是当前可见页——左右滑能滑到底。
     */
    onOpenImage: (List<ImageRef>, Int) -> Unit = { _, _ -> },
    /** ⋯ → 下载到本机：弹确认面板（FR-D9） */
    onDownload: () -> Unit = {},
    /** ⋯ → 下载管理：进下载队列页 */
    onOpenDownloads: () -> Unit = {},
    /**
     * R25：在「相似作品」列表里点某作品 → 打开它的详情。
     * ShellScreen 接 `detailWork = it`（替换当前详情，单层叠加）；从新详情返回回到原底页。
     */
    onOpenWork: (WorkDto) -> Unit = {},
    /**
     * 三态角标（S7）：与在线列表同一枚。
     *
     * 传**函数**而不是值：列表 DTO 的 `source_id` 可能为空或不准，详情接口 merge 回来的那份才对；
     * 传值会让角标一直按旧字段算。
     */
    statusOf: (WorkDto) -> DownloadStatus = { DownloadStatus.UNKNOWN },
    /**
     * 播放器**当前**那条的 mediaId（`PlayerUiState.mediaId`）。行内高亮只认它。
     *
     * R9：以前是详情页自己记一份「点播那一刻的 hash」，播放器切歌后没人回写，
     * 于是"播放页已经到第 3 首、详情页还高亮第 2 首"。UI 不保存播放态的副本（TDD §11.7），
     * 与 `LocalScreen.playingMediaId` 同一套做法。
     */
    playingMediaId: String? = null,
    // 迷你条：详情页盖住整个 Shell，底部条得由它自己再挂一份（用户反馈 #8）。
    // 传 null 表示没有，此时底部导航栏内边距由内容自己吃，不会多出一块空白
    bottomBar: (@Composable () -> Unit)? = null,
) {
    val state by viewModel.state.collectAsState()
    val work = state.work
    var menuOpen by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }

    // R24 收藏到播放列表：VM 在这里建（不走 ShellScreen，那边贴 20KB 提交基线）；
    // key 跟 work.id 走，合并详情后 id 从 0 补全时会换到正确的 VM 并重新取数。
    val context = LocalContext.current
    val container = context.appContainer
    val favoriteViewModel: FavoritePlaylistsViewModel = viewModel(
        key = "favorite-${work.id}",
        factory = FavoritePlaylistsViewModel.factory(
            api = container.remote.api,
            authStore = container.authStore,
            workId = work.id,
            onChanged = container::notifyFavoritesChanged,
        ),
    )
    val favorite by favoriteViewModel.state.collectAsState()

    // 结果提示统一在详情页弹（弹窗关着也看得到）；消费一次即清，避免重组重复弹
    LaunchedEffect(favorite.notice) {
        val notice = favorite.notice ?: return@LaunchedEffect
        val text = when (notice) {
            is FavoriteNotice.Changed -> {
                val name = PlaylistNames.resOf(notice.playlistName)?.let { context.getString(it) }
                    ?: notice.playlistName.orEmpty()
                context.getString(
                    if (notice.added) R.string.favorite_added else R.string.favorite_removed,
                    name,
                )
            }

            is FavoriteNotice.Failed -> context.getString(
                R.string.favorite_failed,
                context.getString(ErrorMessages.resOf(notice.error)),
            )
        }
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        favoriteViewModel.consumeNotice()
    }

    BackHandler(onBack = onClose)

    // 详情页也叠在列表之上，缝隙里的点击别漏下去（与播放页同一个坑，用户反馈 #3）
    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchesBelow()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.detail_back),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = work.source_id ?: "",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
            )
            val downloadStatus = statusOf(work)
            if (downloadStatus == DownloadStatus.LOCAL || downloadStatus == DownloadStatus.NEED_UNZIP) {
                Spacer(Modifier.width(8.dp))
                DownloadBadge(downloadStatus)
            }
            Spacer(Modifier.weight(1f))
            // ⋯ 只放页面级更多操作，不承载导航与设置（PRD §5.2）
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.detail_more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.download_menu_entry), fontSize = 12.5.sp) },
                        onClick = {
                            menuOpen = false
                            onDownload()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.download_menu_manage), fontSize = 12.5.sp) },
                        onClick = {
                            menuOpen = false
                            onOpenDownloads()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.detail_copy_all), fontSize = 12.5.sp) },
                        onClick = {
                            menuOpen = false
                            showInfo = true
                        },
                    )
                }
            }
        }

        // 这里的修饰符链**必须与 bottomBar 无关**（R4 反馈 #1）。
        // 之前是「没有迷你条时给 LazyColumn 加 navigationBarsPadding()」，
        // 于是开始播放那一刻（迷你条出现）这棵子树的修饰符中途变了，
        // 表现是头部的标题/meta/标签整片不画、滚动一下才冒出来。
        // 现在把导航栏内边距挪到列表外面（见文件末尾的占位），
        // 列表自身的修饰符从进页面到退出完全一致。
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
        ) {
            item {
                DetailHeader(
                    work = work,
                    showFavorite = favorite.loggedIn,
                    favorited = favorite.favorited,
                    onFavoriteClick = favoriteViewModel::openDialog,
                )
            }

            item {
                if (state.loading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Spacer(Modifier.height(2.dp))
                }
            }

            state.error?.let { error ->
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(ErrorMessages.resOf(error)),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                        )
                        TextButton(onClick = viewModel::load) {
                            Text(stringResource(R.string.online_retry), fontSize = 12.sp)
                        }
                    }
                }
                return@LazyColumn
            }

            // 既没有音轨也没有相似作品时才是真正的空；只有相似作品时仍要露出 chips 行的「相似作品」
            if (!state.loading && state.groups.isEmpty() && state.neighbors.isEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.detail_empty),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            if (state.groups.isNotEmpty() || state.neighbors.isNotEmpty()) {
                stickyHeader {
                    // 吸顶：音轨有 15 条以上时，不吸顶就得先滚回顶部才能切 chip
                    Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                        Column {
                            Chips(state, viewModel::selectGroup, viewModel::selectSimilar)
                            // R19：隐藏了无SE 音频就说出来。否则"怎么少了几首"只能靠猜
                            if (!state.showSimilar && state.hiddenNoSeCount > 0) {
                                Text(
                                    text = stringResource(
                                        R.string.detail_no_se_hidden,
                                        state.hiddenNoSeCount,
                                    ),
                                    color = TEXT_3,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                                )
                            }
                        }
                    }
                }

                if (state.showSimilar) {
                    // R25：相似作品列表 = 在线作品流同款卡片（WorkCard），只取首屏 20 条不分页
                    items(state.neighbors, key = { it.id }) { neighbor ->
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                            WorkCard(
                                work = neighbor,
                                onClick = { onOpenWork(neighbor) },
                                status = statusOf(neighbor),
                            )
                        }
                    }
                    item {
                        Box(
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
                } else {
                    val group = state.group
                    if (group == DetailGroup.IMAGE) {
                    val rows = state.visible.chunked(3)
                    items(rows.size, key = { it }) { rowIndex ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            rows[rowIndex].forEach { image ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        // 点开全屏（PRD FR-D6b）：批次是整批图，按 key 找下标
                                        .clickable {
                                            val batch = viewModel.imageRefs()
                                            val key = image.hash ?: "${image.folderPath}/${image.title}"
                                            val index = batch.indexOfFirst { it.key == key }
                                                .takeIf { it >= 0 } ?: 0
                                            if (batch.isNotEmpty()) onOpenImage(batch, index)
                                        },
                                ) {
                                    AsyncImage(
                                        // 图片节点没有 mediaStreamUrl，必须走候选链（R3 反馈 #1）
                                        model = viewModel.fileUrl(image),
                                        contentDescription = image.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            repeat(3 - rows[rowIndex].size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    itemsIndexed(state.visible, key = { _, t -> "${t.folderPath}/${t.title}" }) { index, track ->
                        TrackRow(
                            index = index + 1,
                            track = track,
                            playing = PlaybackIds.isCurrentRemote(playingMediaId, track.hash),
                            // R19：无效果音的版本在行尾挂红「无SE」（判定见 NoSeFilter，照搬 asmr.one 官方规则）。
                            // 原来的「词」标记 2026-11-21 用户要求取消，位置让给它
                            noSe = NoSeFilter.isNoSe(track),
                            // 整块音轨区是一个面板：首行给上圆角、末行给下圆角，中间靠分隔线连起来
                            first = index == 0,
                            last = index == state.visible.lastIndex,
                            onClick = when (group) {
                                // TDD §14：三级候选全空的音轨置灰不可点，点了只弹 Toast 等于骗用户。
                                // MP4（VIDEO）落到 else -> null：PRD §6.1 末句「仅展示与下载，不播放」
                                DetailGroup.MP3, DetailGroup.WAV, DetailGroup.OTHER_AUDIO ->
                                    if (viewModel.canPlay(track)) {
                                        { onPlay(track) }
                                    } else {
                                        null
                                    }
                                // FR-D6a：字幕行也要能点——有对应音频就直接播并进歌词，
                                // 没有就在行内展开文本预览，不能点了没反应
                                DetailGroup.SUBTITLE -> {
                                    {
                                        val audio = viewModel.audioFor(track)
                                        if (audio != null) onPlayLyrics(audio) else viewModel.loadPreview(track)
                                    }
                                }
                                else -> null
                            },
                        )
                    }
                }
            }
            }
        }

        // 没有迷你条时也要占出导航栏高度，保证 LazyColumn 修饰符不随播放状态变化（R4 #1）。
        if (bottomBar != null) {
            bottomBar()
        } else {
            Spacer(Modifier.fillMaxWidth().navigationBarsPadding())
        }
    }

    if (showInfo) {
        WorkInfoDialog(work = work, onDismiss = { showInfo = false })
    }

    if (favorite.dialogOpen) {
        FavoritePlaylistDialog(
            state = favorite,
            onDismiss = favoriteViewModel::closeDialog,
            onRetry = favoriteViewModel::retry,
            onLoadMore = favoriteViewModel::loadMore,
            onToggle = favoriteViewModel::toggle,
        )
    }

    // FR-D6a 的后半句：没有对应音频的字幕，行内展开文本预览
    state.preview?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::dismissPreview,
            title = {
                Text(
                    text = preview.title,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                when {
                    preview.text == null -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    preview.text.isBlank() -> Text(
                        text = stringResource(R.string.detail_preview_empty),
                        fontSize = 12.sp,
                    )
                    else -> Text(
                        text = preview.text,
                        fontSize = 11.5.sp,
                        lineHeight = 18.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissPreview) {
                    Text(stringResource(R.string.detail_preview_close), fontSize = 12.sp)
                }
            },
        )
    }
}


/**
 * 格式 chips（PRD FR-D5：按接口实际内容生成，有才显示）。
 *
 * R3 起 mp3 与 wav 是两颗 chip：同一作品常常同时给两套格式，
 * 挤在一颗「音轨 n」里用户没法按格式挑（用户反馈 #3）。
 * 最多 6 颗（MP3 / WAV / 其他音频 / MP4 / 字幕 / 图片），窄屏放不下，所以横向可滚。
 *
 * R25：有相似作品时在最后追加一颗动作型 chip「相似作品」——它不是格式组，
 * 点了把下方内容区切成相似作品列表（`state.showSimilar`），再点任一格式 chip 切回。
 */
@Composable
private fun Chips(
    state: DetailUiState,
    onSelect: (DetailGroup) -> Unit,
    onSimilar: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            // 草稿 `.tabs{padding:18px 16px 0}` + `.panel{margin-top:12px}`：
            // 底部留 12dp 给面板，吸顶时这块底色正好把滚上来的行盖住
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.groups.forEach { group ->
            Chip(
                // 条数与下面的行同源（都读 shownTracks）：隐藏无SE 后 chip 上的数字也要跟着变
                text = stringResource(groupLabelRes(group), state.countOf(group)),
                selected = !state.showSimilar && state.group == group,
            ) {
                onSelect(group)
            }
        }
        if (state.neighbors.isNotEmpty()) {
            Chip(
                text = stringResource(R.string.detail_chip_similar),
                selected = state.showSimilar,
                onClick = onSimilar,
            )
        }
    }
}

/**
 * 格式 chip（设计稿 `.tabs b`）：13sp/600、高 34dp、全圆角、1px 描边。
 *
 * **选中态不再是蓝底实心**：设计稿把强调色收窄到"开关 / 细进度条 / 当前项竖条"三处，
 * 选中改由抬升表面 `--l3` + 白字承担（K2 / K3）。原来这里是一颗亮蓝胶囊，
 * 和页面里唯一该抢眼的"正在播"打架。
 */
@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(CHIP_HEIGHT)
            .clip(CircleShape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    Color.Transparent
                }
            )
            .border(
                1.dp,
                if (selected) {
                    MaterialTheme.colorScheme.outline
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                },
                CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onBackground
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
        )
    }
}

/** 格式 chip 高度（设计稿 `.tabs b` height:34px） */
private val CHIP_HEIGHT = 34.dp
