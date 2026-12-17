package com.localmusic.asmr.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.localmusic.asmr.R
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.core.lyric.LyricLine
import com.localmusic.asmr.core.lyric.LyricParser
import com.localmusic.asmr.playback.PlayerUiState
import com.localmusic.asmr.ui.common.PlayerExpandAnchors
import com.localmusic.asmr.ui.common.TransportIcon
import com.localmusic.asmr.ui.common.TransportKind

/**
 * 播放页的几块「页面」与小组件。
 *
 * 从 `PlayerScreen.kt` 拆出来的：那边只留布局与状态，这边是纯展示，
 * 单文件都不超过 400 行（`AGENTS.md §4`）。
 */

/** 播放页压在模糊封面上的文字配色：不再用不透明底色，靠字色层级 + 双层投影区分 */
internal val TEXT_STRONG = Color.White.copy(alpha = 0.95f)
internal val TEXT_WEAK = Color.White.copy(alpha = 0.62f)

/**
 * 播放页标题 / 演唱者块（设计稿 `.pmeta`：14sp/600/字距 .06em + 11sp/600/字距 .16em）。
 *
 * **双层投影**：草稿给这两行写了**两条** `text-shadow`
 * （`0 1px 2px rgba(0,0,0,.6)` 紧 + `0 1px 14px rgba(0,0,0,.45)` 柔）。
 * Compose 的 `Shadow` 一个 `Text` 只能挂一层，所以这里画两遍：
 * 后面一层字色透明、只留宽而柔的投影，前面一层是实字 + 紧投影 —— 与 CSS 双 shadow 等价。
 *
 * 为什么非要有这两层：设计稿 P1 明确"**不给背景加全屏遮罩**"，
 * 那么压在封面模糊图上的文字就只能靠投影保证可读性，这是不加遮罩的代价换来的补偿。
 */
@Composable
internal fun ShadowedText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 1,
    modifier: Modifier = Modifier,
) {
    // 只放字体层面的属性：TextStyle 没有 maxLines / overflow（那是 Text 的参数）
    val base = TextStyle(
        fontSize = fontSize,
        fontWeight = fontWeight,
        letterSpacing = letterSpacing,
    )
    Box(modifier) {
        // 柔投影层：字色透明，只把 14px 的模糊影画出来
        Text(
            text = text,
            style = base.copy(
                color = Color.Transparent,
                shadow = Shadow(color = Color.Black.copy(alpha = 0.45f), offset = Offset(0f, 1f), blurRadius = 14f),
            ),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
        // 实字层：紧投影（0 1px 2px）
        Text(
            text = text,
            style = base.copy(
                color = color,
                shadow = Shadow(color = Color.Black.copy(alpha = 0.6f), offset = Offset(0f, 1f), blurRadius = 2f),
            ),
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 封面圆角（用户 2026-11-02：四个尖角太锐，要"微弱的弧度"）；与迷你条/飞行封面共用同一个值 */
private val COVER_CORNER = PlayerExpandMath.COVER_CORNER_DP.dp

/**
 * 上一首/下一首：**只留图标，不铺底也不描边**（用户反馈 #6）。
 * 触摸区仍是 44dp，配两侧 8dp 缓冲，点播放键边缘不会误触切歌。
 */
@Composable
internal fun SideButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** 顺序 / 定时：纯文字，无框无底；激活时用主题色区分（用户反馈 #6）。 */
@Composable
internal fun ChipText(text: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 11.5.sp,
        color = if (active) MaterialTheme.colorScheme.primary else TEXT_WEAK,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

/**
 * 封面页。`modifier` 由调用方传入手势（下滑收起只在这一页生效）。
 *
 * **整张铺满可用区域，不裁不拉**（R5 反馈 #5）：
 * 之前这里是「边长 min(宽-56dp, 高-40dp) 的正方形 + Crop」，
 * 横构图（宽幅立绘、多女主并排的封面）两侧被裁掉，看起来就是封面不完整；
 * 换成 fillMaxSize + ContentScale.Fit：按图自身比例缩到刚好放进这块区域，
 * 四边可能留空（背景本来就是同一张图的磨砂版，接得住），但永远看得见整张封面、也不会被拉伸。
 *
 * 封面页与歌词页各自铺满同一个 pager 页位，互不依赖对方内容高度。
 *
 * R17：把这张图的矩形上报给 [PlayerExpandAnchors]（飞行封面的终点），
 * 过渡期间自己隐藏、落定（f=1）再显示——两张在同一矩形是同一张图，切换不可见，
 * 而换回来之后左右滑翻页才跟手。
 */
@Composable
internal fun CoverPage(
    state: PlayerUiState,
    expandAnchors: PlayerExpandAnchors,
    expandProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val artwork = state.artworkUri
        if (artwork != null) {
            // 四角给一点点弧度（用户 2026-11-02 反馈：现在四个尖角太锐）。
            // 关键是**先按图片自身比例占位**再裁：只在 fillMaxSize 的容器上 clip 没用——
            // ContentScale.Fit 会把图缩在容器中间，露出来的还是图片自己的直角。
            //
            // ⚠️ 比例只能在 `onSuccess` 里拿。踩过的坑：改成 `Image(painter = rememberAsyncImagePainter(...))`
            // 之后，图还没解码完时 painter 的 intrinsicSize 是 Unspecified，`Image` 测量阶段会调
            // `Size.requireSpecified()` → `IllegalStateException: Size is unspecified`，
            // 表现为"点开播放页必闪退"（release 包里只有混淆栈，靠 mapping.txt 反查 `g0.f` 才认出是 Size）。
            // 所以：拿不到比例就按原来的 fillMaxSize 画（不裁），成功回调里再换成"按比例占位 + 裁圆角"。
            var ratio by remember(artwork) { mutableStateOf<Float?>(null) }
            val expandReport = Modifier
                .onGloballyPositioned { expandAnchors.fullCover = it.boundsInRoot() }
                .graphicsLayer { alpha = PlayerExpandMath.coverPageAlpha(expandProgress()) }
            AsyncImage(
                model = artwork,
                contentDescription = state.title,
                contentScale = ContentScale.Fit,
                onSuccess = { success ->
                    val drawable = success.result.drawable
                    if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                        ratio = drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight.toFloat()
                    }
                },
                modifier = (ratio?.let {
                    Modifier.aspectRatio(it).clip(RoundedCornerShape(COVER_CORNER))
                } ?: Modifier.fillMaxSize()).then(expandReport),
            )
        } else {
            Text(text = "♪", fontSize = 56.sp, color = TEXT_WEAK)
        }
    }
}

/**
 * 歌词页。
 *
 * 只在**换行时**滚动（`LaunchedEffect(index)`），不是每帧滚——
 * 每帧滚会让用户的上下滑动一直被抢回去。
 *
 * **当前行停在屏幕正中**（R2 反馈 #3，对照网易云/salt.music 那种滚动歌词）：
 * 上下各留半屏 `contentPadding`，滚到第 i 行时它就落在正中，前后几行露在上下方；
 * 字号也放大一档（当前行 19sp、其余 15sp）。
 *
 * **没有字幕也照样有这一页**（R4 反馈 #3）：翻过来是一块空态，
 * 参考网易云——告诉用户"这首就是没有词"，而不是让左滑变成没反应。
 */
@Composable
internal fun LyricsPage(lyrics: List<LyricLine>, positionMs: Long) {
    if (lyrics.isEmpty()) {
        LyricsEmpty()
        return
    }

    val index = LyricParser.indexAt(lyrics, positionMs)
    val listState = rememberLazyListState()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 半屏减一行的高度：滚到第 i 行时它的行首落在页面中线偏上一点，观感是"居中"
        val centerPadding = (maxHeight / 2 - 24.dp).coerceAtLeast(24.dp)

        LaunchedEffect(index) {
            if (index >= 0) {
                runCatching { listState.animateScrollToItem(index) }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentPadding = PaddingValues(vertical = centerPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(lyrics) { i, line ->
                val active = i == index
                Text(
                    text = line.text,
                    color = if (active) TEXT_STRONG else TEXT_WEAK.copy(alpha = 0.34f),
                    fontSize = if (active) 19.sp else 15.sp,
                    lineHeight = if (active) 28.sp else 22.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

/**
 * 无字幕空态（R4 反馈 #3）。
 *
 * 只有一句「暂无歌词」会被当成加载中，所以补一行小字说明是"这首本来就没有"，
 * 并给出歌词应有的位置（屏幕正中），翻过来不会觉得页面是空的。
 */
@Composable
private fun LyricsEmpty() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.5.dp, TEXT_WEAK.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "\u201C\u201D", color = TEXT_WEAK.copy(alpha = 0.8f), fontSize = 22.sp)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.player_lyrics_empty),
                color = TEXT_STRONG.copy(alpha = 0.85f),
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.player_no_lyric),
                color = TEXT_WEAK.copy(alpha = 0.7f),
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
internal fun ResumeBar(positionMs: Long, onContinue: () -> Unit, onRestart: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.resume_message, fmtDuration(positionMs)),
            color = TEXT_STRONG,
            fontSize = 11.5.sp,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRestart) {
            Text(stringResource(R.string.resume_restart), fontSize = 11.sp, color = TEXT_WEAK)
        }
        TextButton(onClick = onContinue) {
            Text(stringResource(R.string.resume_continue), fontSize = 11.5.sp, color = TEXT_STRONG)
        }
    }
}

