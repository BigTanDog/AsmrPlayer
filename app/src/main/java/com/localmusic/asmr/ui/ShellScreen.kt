package com.localmusic.asmr.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.gson.Gson
import com.localmusic.asmr.R
import com.localmusic.asmr.appContainer
import com.localmusic.asmr.data.auth.AuthState
import com.localmusic.asmr.data.auth.personalEntriesVisible
import com.localmusic.asmr.data.download.DownloadStatus
import com.localmusic.asmr.data.download.DownloadStatusRules
import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.data.remote.ReviewFilter
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.data.settings.SettingsStore
import com.localmusic.asmr.feature.detail.DetailScreen
import com.localmusic.asmr.feature.download.DownloadPanelHost
import com.localmusic.asmr.feature.download.DownloadSaveHost
import com.localmusic.asmr.feature.download.DownloadScreen
import com.localmusic.asmr.feature.detail.DetailViewModel
import com.localmusic.asmr.feature.detail.openWorkFromPlayer
import com.localmusic.asmr.feature.feed.FeedSource
import com.localmusic.asmr.feature.feed.WorksFeedViewModel
import com.localmusic.asmr.feature.image.ImageViewerScreen
import com.localmusic.asmr.feature.image.ViewerState
import com.localmusic.asmr.feature.local.LocalPhase
import com.localmusic.asmr.feature.local.LocalScreen
import com.localmusic.asmr.feature.local.LocalViewModel
import com.localmusic.asmr.feature.online.OnlineScreen
import com.localmusic.asmr.feature.online.OnlineViewModel
import com.localmusic.asmr.feature.personal.CollectionScreen
import com.localmusic.asmr.feature.personal.PlaylistScreen
import com.localmusic.asmr.feature.personal.PlaylistViewModel
import com.localmusic.asmr.feature.personal.TagFeedScreen
import com.localmusic.asmr.feature.player.PlayerExpandState
import com.localmusic.asmr.feature.player.PlayerOverlay
import com.localmusic.asmr.feature.settings.SettingsScreen
import com.localmusic.asmr.feature.settings.SettingsViewModel
import com.localmusic.asmr.ui.common.KeepAliveDialog
import com.localmusic.asmr.ui.common.MiniPlayer
import com.localmusic.asmr.ui.common.PersonalEntries
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** 保活引导的主动弹出间隔（PRD §5.5） */
private const val KEEPALIVE_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000

/**
 * 详情页的 [WorkDto] 存进 Bundle：转成 JSON 字符串。
 *
 * DTO 是 Gson 的产物、没做 Parcelable，直接 remember 会**转屏退回列表**（HANDOVER 坑 22）。
 * 详情页在 S6 之后常驻迷你条、又承担"点一首直接播"的入口，转屏掉到列表越来越扎眼，
 * 这轮把它顺手收了：字段不多，序列化一次的开销可以忽略。
 */
private val WorkDtoSaver: Saver<WorkDto?, String> = Saver(
    save = { work -> work?.let { runCatching { Gson().toJson(it) }.getOrNull() } },
    restore = { json -> runCatching { Gson().fromJson(json, WorkDto::class.java) }.getOrNull() },
)

/**
 * 图片查看器的状态也存 JSON：转屏后查看器要还开着（坑 22）。
 * 用同一个 Gson 方案，不额外要求 `ImageRef` 实现 Parcelable。
 */
private val ViewerStateSaver: Saver<ViewerState?, String> = Saver(
    save = { state -> state?.let { runCatching { Gson().toJson(it) }.getOrNull() } },
    restore = { json -> runCatching { Gson().fromJson(json, ViewerState::class.java) }.getOrNull() },
)

/**
 * 一级容器：顶部双段控件 + 右侧动作区，底部只有 MiniPlayer。
 * **不使用底部导航栏、侧边抽屉或汉堡菜单**（PRD §5.2）。
 *
 * 从 `MainActivity.kt` 拆出来的（workbuddy 审阅意见 ③：那边已经 405 行）。
 */
@Composable
internal fun ShellScreen() {
    val context = LocalContext.current
    val container = context.appContainer

    val localViewModel: LocalViewModel = viewModel(factory = LocalViewModel.factory(container))
    val localState by localViewModel.state.collectAsState()

    val playback = container.playback
    val playerState by playback.state.collectAsState()
    val sleepUntil by playback.sleepTimer.activeUntil.collectAsState()
    val lyricsMap by container.lyrics.lines.collectAsState()
    // 按当前曲目的 mediaId 取词：本地是 local:{docId}，在线是 asmr:{hash}，两边同一套查法
    val currentLyrics = lyricsMap[playerState.mediaId].orEmpty()

    // 这几个是"当前在哪个界面"的状态：转屏会重建 Activity，用 remember 会被重置。
    // detailWork 用 WorkDtoSaver 存成 JSON，转屏后详情页还开着（HANDOVER 坑 22 已收口）。
    var tab by rememberSaveable { mutableStateOf(TAB_LOCAL) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showKeepAlive by rememberSaveable { mutableStateOf(false) }
    var detailWork by rememberSaveable(stateSaver = WorkDtoSaver) { mutableStateOf<WorkDto?>(null) }
    // 个人内容（P3 / S8）：三个开关都必须 rememberSaveable，否则转屏就退回在线页（坑 22）。
    // showTagFeed 与 tagId 刻意分开：点上下文条的 ✕ 只清 tagId，页面要留着显示普通作品流。
    var showCollection by rememberSaveable { mutableStateOf(false) }
    var showPlaylists by rememberSaveable { mutableStateOf(false) }
    var showTagFeed by rememberSaveable { mutableStateOf(false) }
    var tagId by rememberSaveable { mutableStateOf<String?>(null) }
    var tagName by rememberSaveable { mutableStateOf<String?>(null) }
    var viewer by rememberSaveable(stateSaver = ViewerStateSaver) { mutableStateOf<ViewerState?>(null) }
    // 下载页与确认面板（S7）
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    var showDownloadPanel by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var notificationAsked by remember { mutableStateOf(false) }

    // 登录态：入口是否出现只看它（未登录 / 还在读盘时一律不渲染，PRD FR-A2）
    val authState by container.authStore.state.collectAsState()
    val collectionListValue by container.settings.collectionList.collectAsState(
        initial = SettingsStore.COLLECTION_PROGRESS,
    )
    val personalEntries = if (personalEntriesVisible(authState)) {
        PersonalEntries(
            userName = (authState as AuthState.LoggedIn).name,
            onOpenCollection = { showCollection = true },
            onOpenPlaylists = { showPlaylists = true },
        )
    } else {
        null
    }
    val sessionExpired = authState is AuthState.Expired

    // 三态角标：一次扫描（5 秒 TTL）后列表只查表，不让每张卡自己扫目录
    val scan by container.downloadIndex.scan.collectAsState()
    val statusOf: (WorkDto) -> DownloadStatus = remember(scan) {
        { work -> DownloadStatusRules.of(work.source_id, scan) }
    }
    val downloadTasks by container.downloadEngine.tasks.collectAsState()
    // 已完成/待保存也要能进下载页清除或重存，只数 isActive 会让入口消失。
    val hasDownloadTasks = downloadTasks.isNotEmpty()
    val downloadCount = downloadTasks.count { it.isActive }

    // R17 播放页联动：状态机（进度 / 锚点 / 开着没有 / 停在第几页）在 PlayerExpandState 里，
    // Saver 只落盘"开着没有"和"停在第几页"，转屏恢复不重放动画（坑 22）。
    val playerExpand = rememberSaveable(saver = PlayerExpandState.Saver) { PlayerExpandState() }
    val uiScope = rememberCoroutineScope()

    // 个人内容页也常驻迷你条（与详情页同一个理由：不能一进页面就看不到在播什么）
    val miniBar: (@Composable () -> Unit)? = if (playerState.hasQueue) {
        {
            MiniPlayer(
                state = playerState,
                positionMs = positionMs,
                onToggle = playback::togglePlayPause,
                onOpen = { playerExpand.open(0, uiScope) },
                expandAnchors = playerExpand.anchors,
                expandProgress = playerExpand.progressValue,
            )
        }
    } else {
        null
    }

    LaunchedEffect(Unit) { playback.connect() }

    LaunchedEffect(tab, detailWork?.id) { container.downloadIndex.refresh() }

    // 回前台自动刷新（PRD FR-L7）：只比目录指纹，变了才重建，不轮询
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) localViewModel.onForeground()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // PRD §5.5 第 3 条：首次成功播放之后弹一次保活引导，7 天内不再主动弹
    LaunchedEffect(playerState.isPlaying) {
        if (!playerState.isPlaying) return@LaunchedEffect
        val shownAt = container.settings.keepaliveShownAt.first()
        if (System.currentTimeMillis() - shownAt > KEEPALIVE_INTERVAL_MS) {
            showKeepAlive = true
            container.settings.markKeepaliveShown()
        }
    }

    // 候选地址全部失败：一次性提示，消费后立刻清掉，避免重组时反复弹
    LaunchedEffect(playerState.failedMediaId) {
        if (playerState.failedMediaId != null) {
            Toast.makeText(context, R.string.error_sources_exhausted, Toast.LENGTH_SHORT).show()
            playback.clearPlaybackError()
        }
    }

    // 位置只在界面可见时轮询：播放器是唯一真相，UI 不自己算
    LaunchedEffect(playerState.hasQueue, playerState.isPlaying) {
        while (true) {
            positionMs = playback.currentPositionMs()
            delay(500L)
        }
    }

    // 通知权限放在首次播放时申请（PRD §5.5），不在启动时弹
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(playerState.isPlaying) {
        if (!playerState.isPlaying || notificationAsked) return@LaunchedEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        notificationAsked = true
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
        ) {
            TopBar(
                tab = tab,
                onSelect = { tab = it },
                showRefresh = tab == TAB_LOCAL && localState.phase != LocalPhase.NO_PERMISSION,
                onRefresh = localViewModel::refresh,
                onSettings = { showSettings = true },
                hasDownloadTasks = hasDownloadTasks,
                downloadCount = downloadCount,
                onDownloads = { showDownloads = true },
            )

            if (tab == TAB_LOCAL) {
                LocalScreen(
                    viewModel = localViewModel,
                    playingMediaId = playerState.mediaId.takeIf { playerState.hasQueue },
                    positionMs = positionMs,
                    onOpenImage = { items, index -> viewer = ViewerState(items, index) },
                    modifier = Modifier.weight(1f),
                )
            } else {
                // ViewModel 放在分支里创建：它的 init 会发第一个网络请求，
                // 不该在用户还没点「在线」时就打出去
                val onlineViewModel: OnlineViewModel = viewModel(
                    factory = OnlineViewModel.factory(container.remote, container.settings)
                )
                OnlineScreen(
                    viewModel = onlineViewModel,
                    onOpenDetail = { detailWork = it },
                    modifier = Modifier.weight(1f),
                    // 未登录传 null：chips 行与今天一模一样，不多一个入口
                    personal = personalEntries,
                    statusOf = statusOf,
                )
            }

            if (playerState.hasQueue) {
                // 迷你条自己吃 navigationBarsPadding：底色一直铺到屏幕最下沿，
                // 上面不再重复内缩，否则底部会多出一截空白
                MiniPlayer(
                    state = playerState,
                    positionMs = positionMs,
                    onToggle = playback::togglePlayPause,
                    onOpen = { playerExpand.open(0, uiScope) },
                    expandAnchors = playerExpand.anchors,
                    expandProgress = playerExpand.progressValue,
                )
            } else {
                Spacer(Modifier.fillMaxWidth().navigationBarsPadding())
            }
        }

        if (showSettings) {
            val settingsViewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.factory(container)
            )
            SettingsScreen(
                viewModel = settingsViewModel,
                onClose = { showSettings = false },
                onOpenAppSettings = { openAppSettings(context) },
                downloadActiveCount = downloadCount,
                downloadTotalCount = downloadTasks.size,
                onOpenDownloads = { showDownloads = true },
            )
        }

        if (showKeepAlive) {
            KeepAliveDialog(
                onDismiss = { showKeepAlive = false },
                onOpenSettings = {
                    showKeepAlive = false
                    openAppSettings(context)
                },
            )
        }

        if (showCollection) {
            CollectionPage(
                container = container,
                filter = ReviewFilter.ofStorage(collectionListValue),
                expired = sessionExpired,
                onClose = { showCollection = false },
                onOpenDetail = { detailWork = it },
                bottomBar = miniBar,
                statusOf = statusOf,
            )
        }

        if (showPlaylists) {
            PlaylistsPage(
                container = container,
                onClose = { showPlaylists = false },
                onOpenTag = { id, name ->
                    tagId = id
                    tagName = name
                    showTagFeed = true
                },
                bottomBar = miniBar,
            )
        }

        if (showTagFeed) {
            TagFeedPage(
                container = container,
                tagId = tagId,
                tagName = tagName,
                expired = sessionExpired,
                personal = personalEntries,
                onClearTag = {
                    tagId = null
                    tagName = null
                },
                onClose = {
                    showTagFeed = false
                    tagId = null
                    tagName = null
                },
                onOpenDetail = { detailWork = it },
                bottomBar = miniBar,
                statusOf = statusOf,
            )
        }

        detailWork?.let { work ->
            val detailViewModel: DetailViewModel = viewModel(
                key = "detail-${work.id}",
                factory = DetailViewModel.factory(
                    work = work,
                    api = container.remote.api,
                    resolver = container.streamResolver,
                    fetcher = container.subtitleFetcher,
                    lyricsLoader = container.remoteLyrics,
                    // R19：详情页要读「隐藏无效果音音频」开关
                    settings = container.settings,
                ),
            )
            fun startPlayback(track: FlatTrack, openPlayerPage: Int?) {
                val ready = detailViewModel.buildPlayback(track)
                if (ready == null) {
                    Toast.makeText(context, R.string.detail_play_failed, Toast.LENGTH_SHORT).show()
                    return
                }
                playback.play(ready.items, ready.startIndex, ready.fallbacks)
                detailViewModel.loadLayerLyrics(track)
                if (openPlayerPage != null) {
                    // 从字幕行起播：直接展开到歌词页（FR-D6a）；封面页在屏幕外，
                    // 叠层按 decisions/043 跳过飞行封面，只做背景揭示 + 内容渐入
                    playerExpand.open(openPlayerPage, uiScope)
                }
            }

            DetailScreen(
                viewModel = detailViewModel,
                onClose = { detailWork = null },
                onPlay = { track -> startPlayback(track, openPlayerPage = null) },
                // FR-D6a：字幕行有对应音频 → 起播并直接打开歌词页
                onPlayLyrics = { track -> startPlayback(track, openPlayerPage = 1) },
                onOpenImage = { items, index -> viewer = ViewerState(items, index) },
                onDownload = { showDownloadPanel = true },
                onOpenDownloads = { showDownloads = true },
                onOpenWork = { detailWork = it },
                // 传函数而不是值：详情接口 merge 回来的 source_id 可能和列表那条不一样
                statusOf = statusOf,
                // 当前播放态从播放器派生，不在详情页存副本（R9）。
                playingMediaId = playerState.mediaId.takeIf { playerState.hasQueue },
                // 详情页盖住整个 Shell，底部迷你条得在这里再挂一份（S6 用户反馈 #8）
                bottomBar = if (playerState.hasQueue) {
                    {
                        MiniPlayer(
                            state = playerState,
                            positionMs = positionMs,
                            onToggle = playback::togglePlayPause,
                            onOpen = { playerExpand.open(0, uiScope) },
                            expandAnchors = playerExpand.anchors,
                            expandProgress = playerExpand.progressValue,
                        )
                    }
                } else {
                    null
                },
            )

            // 下载确认面板（PRD FR-DL1）：默认勾选当前 chip，只列可下载组。
            // 面板本体与入队 Toast 在 DownloadPanelHost（R19 拆出，控 ShellScreen 的 20KB 基线）
            if (showDownloadPanel) {
                DownloadPanelHost(
                    work = work,
                    viewModel = detailViewModel,
                    engine = container.downloadEngine,
                    onDismiss = { showDownloadPanel = false },
                )
            }
        }

        if (playerExpand.overlayVisible) {
            // 播放页叠层（R17）：背景/飞行封面/手势都在 PlayerOverlay 里
            PlayerOverlay(
                progress = playerExpand.progress,
                anchors = playerExpand.anchors,
                state = playerState,
                positionMs = positionMs,
                sleepActiveUntil = sleepUntil,
                lyrics = currentLyrics,
                initialPage = playerExpand.startPage,
                playback = playback,
                onCollapse = { playerExpand.close(uiScope) },
                canDrag = playerExpand.canDrag,
                // R20：点标题先在后层打开作品详情，再收起播放页；本地曲目拿到 null（不挂点击）
                onOpenDetail = openWorkFromPlayer(
                    uiScope, container.remote.api, playerState.mediaId, detailWork,
                ) { dto ->
                    if (dto == null) {
                        Toast.makeText(context, R.string.player_open_detail_failed, Toast.LENGTH_SHORT).show()
                    } else {
                        detailWork = dto
                        playerExpand.close(uiScope)
                    }
                },
            )
        }

        if (showDownloads) {
            DownloadScreen(engine = container.downloadEngine, onClose = { showDownloads = false })
        }

        // 图片查看器压在最上层：从详情页点开的图不能被正在放歌的播放页挡住
        viewer?.let { state ->
            ImageViewerScreen(
                items = state.items,
                startIndex = state.index,
                onClose = { viewer = null },
            )
        }

        // 保存框宿主：必须在**始终在组合里**的位置，否则下载完成时页面没开就丢事件
        DownloadSaveHost(
            engine = container.downloadEngine,
            onSaved = { container.downloadIndex.invalidate() },
        )
    }
}

private fun openAppSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
