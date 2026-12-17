package com.localmusic.asmr.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.feature.player.PlayerExpandMath
import com.localmusic.asmr.playback.PlayerUiState
import com.localmusic.asmr.ui.theme.TEXT_3

/**
 * 底部迷你播放条（PRD §5.2：底部只有它，没有导航栏）。
 *
 * 按 `redesign-v4` 的 `.mini` 重做：
 * - 高 **78dp**，通栏，**顶部直角**（设计稿没有圆角，靠 1px 描边 + 投影与内容分层）；
 * - 顶部 2dp 进度线用强调色，本身就是分界线；
 * - 封面 **52dp / 圆角 6dp**（用户 2026-11-13：封面再大一圈、四个角的弧度与播放页封面一致，
 *   所以从 40dp/10dp 改过来，圆角取 `PlayerExpandMath.COVER_CORNER_DP` 这个单源），
 *   标题 12sp·medium，时间 11sp·第三级色；
 * - 右侧播放键 **44×44** 命中区（设计稿把触控统一到 44）。
 *
 * 文字被裁的历史坑（用户两次反馈）：**行高要给够**——Row 固定 78dp、两个 Text 都用
 * `lineHeight` 限死、外层不再叠 `weight` 之外的约束，否则字会被上下切掉一条。
 *
 * R17：把自己与封面的矩形上报给 [PlayerExpandAnchors]（播放页展开动画的起点），
 * 展开时整条按 `miniAlpha` 淡出、封面按 `miniCoverAlpha` 直接隐藏（飞行封面接管，避免叠两张）。
 */
@Composable
fun MiniPlayer(
    state: PlayerUiState,
    positionMs: Long,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    expandAnchors: PlayerExpandAnchors,
    expandProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val fraction = if (state.durationMs > 0L) {
        (positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = PlayerExpandMath.miniAlpha(expandProgress()) }
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .navigationBarsPadding()
            .clickable(onClick = onOpen)
            .onGloballyPositioned { expandAnchors.miniBar = it.boundsInRoot() },
    ) {
        // 顶部进度线：既是进度，也是与上方内容的分界（设计稿 .mini .pg）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.White.copy(alpha = 0.10f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(MINI_HEIGHT)
                // 行高不变；底部多留 ROW_BOTTOM_INSET，内容（封面/文字/播放键）整体上移其一半（用户 2026-11-13：-3dp）
                .padding(start = 14.dp, end = 14.dp, bottom = ROW_BOTTOM_INSET),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    // 只有封面右移，文字与播放键不动（用户 2026-11-13：+2dp）
                    .offset(x = COVER_SHIFT_X)
                    .size(MINI_COVER_SIZE)
                    .graphicsLayer { alpha = PlayerExpandMath.miniCoverAlpha(expandProgress()) }
                    .clip(RoundedCornerShape(PlayerExpandMath.COVER_CORNER_DP.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .onGloballyPositioned { expandAnchors.miniCover = it.boundsInRoot() },
                contentAlignment = Alignment.Center,
            ) {
                val artwork = state.artworkUri
                if (artwork != null) {
                    AsyncImage(
                        model = artwork,
                        contentDescription = state.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(text = "♪", fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.title,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${fmtDuration(positionMs)} / ${fmtDuration(state.durationMs)}",
                    color = TEXT_3,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center,
            ) {
                TransportIcon(
                    kind = if (state.isPlaying) TransportKind.Pause else TransportKind.Play,
                    tint = MaterialTheme.colorScheme.onBackground,
                    size = 20.dp,
                )
            }
        }
    }
}

/** 设计稿 `.mini` 高度；改它要同步各页面底部让位的数值 */
internal val MINI_HEIGHT = 78.dp

/** 迷你条封面边长（用户 2026-11-13 定为 52dp：40dp 偏小；78dp 行高下上下各留 13dp） */
internal val MINI_COVER_SIZE = 52.dp

/** 行内容整体上移 3dp：行高保持 78dp 不变，靠底部内边距 6dp 把居中的内容顶上去一半 */
private val ROW_BOTTOM_INSET = 6.dp

/** 条内封面单独右移 2dp（文字、播放键不跟着动） */
private val COVER_SHIFT_X = 2.dp
