package com.localmusic.asmr.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.localmusic.asmr.R
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.core.lyric.LyricLine
import com.localmusic.asmr.playback.DebugStream
import com.localmusic.asmr.playback.PlayerUiState
import com.localmusic.asmr.ui.common.PlayerExpandAnchors
import com.localmusic.asmr.ui.common.TransportIcon
import com.localmusic.asmr.ui.common.TransportKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 页数固定两页：封面 + 歌词（无字幕时歌词页显示空态，R4 反馈 #3）。
 * 下滑收起的阈值/判定已迁到 [PlayerExpandMath]（R17）。
 */
private const val PLAYER_PAGE_COUNT = 2

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(
    state: PlayerUiState,
    positionMs: Long,
    sleepActiveUntil: Long?,
    sleepAfterCurrent: Boolean,
    lyrics: List<LyricLine>,
    /** 打开时停在第几页：0 封面、1 歌词（详情页点字幕行时直接进歌词页，FR-D6a） */
    initialPage: Int = 0,
    /** R17：展开进度（0=条，1=全屏）与锚点，用于内容渐入 / 控件升降 / 封面交接 */
    expandAnchors: PlayerExpandAnchors,
    expandProgress: () -> Float,
    /** 下滑收起手势，由 [PlayerExpandHost] 构建；只挂在封面页上 */
    coverDrag: Modifier,
    onClose: () -> Unit,
    /**
     * 点标题打开当前作品的详情页（R20）。**null = 本地曲目**，标题保持"点了没反应"的原样：
     * 本地音频没有作品详情，假的点击反馈只会让人以为卡了（`decisions/046`）。
     */
    onOpenDetail: (() -> Unit)? = null,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onCycleRepeat: () -> Unit,
    onAcceptResume: () -> Unit,
    onDismissResume: () -> Unit,
    onSleepTimer: (Int) -> Unit,
    onSleepAfterCurrent: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
) {
    val context = LocalContext.current
    val debugAvailable = remember { DebugStream.available(context) }
    var breakStream by remember { mutableStateOf(DebugStream.breakFirstCandidate) }
    var showQueue by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    // 歌词页**永远存在**（R4 反馈 #3，推翻 FR-Y5 的旧口径）：
    // 没有字幕时左滑过去看到「暂无歌词」空态，而不是滑不动——
    // 「滑了没反应」会被当成卡死，用户第一反应是继续用力划。
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, PLAYER_PAGE_COUNT - 1),
        pageCount = { PLAYER_PAGE_COUNT },
    )

    val duration = state.durationMs.coerceAtLeast(1L)
    val progress = if (dragging) dragValue else (positionMs.toFloat() / duration).coerceIn(0f, 1f)

    // 收起（back / 下行箭头 / 下滑过阈值）：停在歌词页时**先回到封面页**再收起，
    // 否则封面要从屏幕外飞回条上（decisions/043）。
    val scope = rememberCoroutineScope()
    val requestClose: () -> Unit = {
        scope.launch {
            if (pagerState.currentPage != 0) {
                pagerState.scrollToPage(0)
                withFrameNanos { }
            }
            onClose()
        }
    }
    BackHandler(onBack = requestClose)

    // 页面卡片自己不再铺背景、不再兜触摸：背景揭示与裁剪都在 [PlayerExpandHost] 里做（R17），
    // 空白处的 down 由宿主根节点的 blockTouchesBelow 吃掉（decisions/014）。
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = PlayerExpandMath.contentAlpha(expandProgress()) }
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = requestClose) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.player_collapse),
                    tint = TEXT_WEAK,
                )
            }
            Spacer(Modifier.weight(1f))
            // 队列面板入口（PRD FR-P4）：数据来自 MediaController，不是 UI 自建副本
            IconButton(onClick = { showQueue = true }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription = stringResource(R.string.player_queue),
                    tint = TEXT_WEAK,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Column(
            Modifier
                .padding(horizontal = 32.dp)
                .graphicsLayer {
                    translationY = PlayerExpandMath.contentRiseDp(expandProgress()).dp.toPx()
                },
        ) {
                // 设计稿 `.pmeta .id`：14sp/600/字距 .06em，双层投影（见 ShadowedText）
                ShadowedText(
                    text = state.title.ifBlank { stringResource(R.string.player_no_track) },
                    color = Color(0xFFFAF6F0).copy(alpha = 0.94f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.84.sp,
                    maxLines = 2,
                    // 点标题 → 打开作品详情（R20，在线曲目才有）；长按仍是断流开关的隐藏入口，
                    // 只在 debuggable 包上生效（S5 候选链验证用）
                    modifier = Modifier.combinedClickable(
                        onClick = { onOpenDetail?.invoke() },
                        onLongClick = { if (debugAvailable) breakStream = DebugStream.toggle() },
                    ),
                )
                if (breakStream) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.player_debug_break_stream),
                        color = Color(0xFFE8C766),
                        fontSize = 9.5.sp,
                    )
                }
                if (state.artist.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    // 设计稿 `.pmeta .sub`：11sp/600/字距 .16em + 55% 白
                    ShadowedText(
                        text = state.artist,
                        color = Color(0xFFF4EFE8).copy(alpha = 0.55f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.76.sp,
                        maxLines = 1,
                    )
                }
            }

        Spacer(Modifier.height(12.dp))

        // 左右滑切换：封面 ⇄ 歌词。这里**不能再加 Spacer(weight(1f))**：
        // 之前那句占位和 pager 平分剩余高度，封面/歌词只剩半屏，下面全是空白（用户反馈 #4）
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            if (page == 0) {
                // 下滑手势只挂封面页（TDD §11.8）；歌词页的纵向手势全留给 LazyColumn
                CoverPage(
                    state = state,
                    expandAnchors = expandAnchors,
                    expandProgress = expandProgress,
                    modifier = if (pagerState.currentPage == 0) coverDrag else Modifier,
                )
            } else {
                LyricsPage(lyrics = lyrics, positionMs = positionMs)
            }
        }

        state.resumeSuggestion?.let { suggestion ->
            // 提示条不能一直挂着：5 秒后自动收起，避免长期占着屏幕也避免挡住封面
            LaunchedEffect(suggestion.mediaId) {
                delay(5_000)
                onDismissResume()
            }
            Spacer(Modifier.height(12.dp))
            ResumeBar(
                positionMs = suggestion.positionMs,
                onContinue = onAcceptResume,
                onRestart = onDismissResume,
            )
        }

        Spacer(Modifier.height(14.dp))

        // 进度条与走带键：与面板同步，从屏幕底缘外升进来 / 收回（用户第三轮反馈 #1）
        // 三层 graphicsLayer 都只读 progress，不触发重组
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .graphicsLayer {
                    translationY = PlayerExpandMath.controlsRiseDp(expandProgress()).dp.toPx()
                },
        ) {
            // 替代 M3 Slider：触摸区只有 24dp，且纯点击不 seek（用户反馈 #3）
            PlayerProgressBar(
                progress = progress,
                dragging = dragging,
                onDrag = {
                    dragging = true
                    dragValue = it
                },
                onDragFinished = {
                    // 松手才真正 seek；拖动中时间显示跟着拖动值走
                    onSeek(seekTargetMs(it, state.durationMs))
                    dragging = false
                },
            )
            Row(Modifier.fillMaxWidth()) {
                Text(
                    text = fmtDuration(if (dragging) seekTargetMs(dragValue, state.durationMs) else positionMs),
                    color = TEXT_WEAK,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = fmtDuration(state.durationMs),
                    color = TEXT_WEAK,
                    fontSize = 11.sp,
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        // 用户反馈 #6：去掉所有外框与底板，只留图形与文字
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .graphicsLayer {
                    translationY = PlayerExpandMath.controlsRiseDp(expandProgress()).dp.toPx()
                },
            verticalAlignment = Alignment.CenterVertically,
            // 不用 SpaceEvenly：它会把「上一首/下一首」挤到播放键两侧 4dp 处，
            // 点播放键边缘就会误触切歌。改成固定间距，让两边各留出缓冲。
            horizontalArrangement = Arrangement.Center,
        ) {
            ChipText(
                text = stringResource(
                    // Player.REPEAT_MODE_ONE = 1，REPEAT_MODE_ALL = 2；写反会让「循环」实际是单曲
                    when (state.repeatMode) {
                        Player.REPEAT_MODE_ONE -> R.string.player_repeat_one
                        Player.REPEAT_MODE_ALL -> R.string.player_repeat_all
                        else -> R.string.player_repeat_off
                    }
                ),
                active = state.repeatMode != 0,
                onClick = onCycleRepeat,
            )
            Spacer(Modifier.width(14.dp))
            SideButton(onClick = onPrev) {
                TransportIcon(
                    kind = TransportKind.Prev,
                    tint = Color.White.copy(alpha = 0.92f),
                    size = 30.dp,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                TransportIcon(
                    kind = if (state.isPlaying) TransportKind.Pause else TransportKind.Play,
                    tint = Color.White,
                    size = 38.dp,
                )
            }
            Spacer(Modifier.width(8.dp))
            SideButton(onClick = onNext) {
                TransportIcon(
                    kind = TransportKind.Next,
                    tint = Color.White.copy(alpha = 0.92f),
                    size = 30.dp,
                )
            }
            Spacer(Modifier.width(14.dp))
            ChipText(
                text = stringResource(R.string.player_sleep),
                active = sleepActiveUntil != null || sleepAfterCurrent,
                onClick = { showSleepDialog = true },
            )
        }

        Spacer(Modifier.height(18.dp))
    }

    if (showQueue) {
        QueueSheet(
            queue = state.queue,
            currentIndex = state.queueIndex,
            onDismiss = { showQueue = false },
            onPlayAt = {
                showQueue = false
                onPlayAt(it)
            },
            onRemoveAt = onRemoveAt,
        )
    }

    if (showSleepDialog) {
        SleepTimerDialog(
            activeUntil = sleepActiveUntil,
            afterCurrent = sleepAfterCurrent,
            onDismiss = { showSleepDialog = false },
            onPick = { minutes ->
                onSleepTimer(minutes)
                showSleepDialog = false
            },
            onAfterCurrent = {
                onSleepAfterCurrent()
                showSleepDialog = false
            },
        )
    }
}
