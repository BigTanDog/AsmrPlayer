package com.localmusic.asmr.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.playback.QueueItem
import com.localmusic.asmr.ui.theme.TEXT_3
import com.localmusic.asmr.ui.theme.TEXT_4

/**
 * 队列面板（PRD FR-P4 / TDD §11.7），按 `redesign-v4` 的 `.sheet` / `.handle` / `.qrow` 重做。
 *
 * - 数据源是 `MediaController` 的快照（[QueueItem] 由 `PlaybackConnection.syncState` 重建），
 *   UI 不保存副本；
 * - 点一条跳播，左滑移除。
 *
 * 2026-11-02 第三轮（用户："队列尚未按草稿改好"）：上一轮只搬了底色与竖条，**结构没搬**——
 * 草稿每一行是**定高 48dp 的同一副骨架**（序号 / 标题 / 右列），行距 6dp；
 * 当前项的竖条是**绝对定位在左边缘**的，不占正文内距，所以六行的标题左边界是一条直线。
 * 之前把竖条塞进 Row 里再加 9dp spacer，当前行标题就比别的行右移 12dp，看着"没对齐"。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    queue: List<QueueItem>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onPlayAt: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val queueLabel = stringResource(R.string.player_queue)
    val countSuffix = stringResource(R.string.player_queue_count_suffix, queue.size)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        // 草稿 .sheet：顶部圆角 24（M3 默认 28，视觉上偏"胖"）
        shape = RoundedCornerShape(topStart = SHEET_RADIUS, topEnd = SHEET_RADIUS),
        dragHandle = { QueueHandle() },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                // 草稿：标题 17sp/600，计数用 12sp 的第四级字色（`.sheet h4 span`）
                text = buildAnnotatedString {
                    append(queueLabel)
                    withStyle(
                        SpanStyle(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            color = TEXT_4,
                        )
                    ) { append(countSuffix) }
                },
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
            )

            LazyColumn(
                modifier = Modifier.fillMaxHeight(0.72f),
                contentPadding = PaddingValues(
                    start = LIST_H_PADDING,
                    end = LIST_H_PADDING,
                    bottom = BOTTOM_SPACE,
                ),
                // 行距交给 LazyColumn 统一给：原来是每行 padding(vertical = 3dp) 凑出来的 6dp，
                // 一改行高就跟着漂，而且首末行会多出 3dp 空白
                verticalArrangement = Arrangement.spacedBy(ROW_GAP),
            ) {
                // key 只用 mediaId：带上 index 的话，删掉一条后面全部换 key，滑走动画会错位
                itemsIndexed(queue, key = { _, item -> item.mediaId }) { index, item ->
                    QueueRow(
                        item = item,
                        index = index,
                        current = index == currentIndex,
                        onPlay = { onPlayAt(index) },
                        onRemove = { onRemoveAt(index) },
                    )
                }
            }
        }
    }
}

/** 草稿 `.handle`：38×4 / r2 / 暖白 16% / 上距 10 */
@Composable
private fun QueueHandle() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(38.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.16f)),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueRow(
    item: QueueItem,
    index: Int,
    current: Boolean,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    // 左滑移除；只允许从右往左，避免和"返回上一级"的手势混淆。
    //
    // **恒返回 false**：onRemove 只是把请求发给 MediaController，真正删除是异步的。
    // 以前返回 true 让行立刻进入"已划走"状态，删得慢的时候这一行就卡在划走态不动，
    // 慢速左滑几次攒出一堆只有「移除」的红色空行（用户反馈 #1 截图）。
    // 现在行自己弹回原位，真删掉时由列表少一行来体现。
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onRemove()
            false
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(ROW_RADIUS))
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.18f))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    text = stringResource(R.string.player_queue_remove),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 11.5.sp,
                )
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // 草稿 .qrow 的定高：行高一致靠这一句，别再靠内容撑
                .height(ROW_HEIGHT)
                .clip(RoundedCornerShape(ROW_RADIUS))
                // 先铺一层不透明底色再叠状态色：只用半透明色时，
                // SwipeToDismissBox 背后的「移除」文字会从当前曲目那行透出来（HANDOVER 坑 16）
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .background(
                    if (current) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
                    } else {
                        Color.White.copy(alpha = 0.022f)
                    }
                )
                .border(
                    1.dp,
                    if (current) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                    } else {
                        Color.White.copy(alpha = 0.05f)
                    },
                    RoundedCornerShape(ROW_RADIUS),
                )
                .clickable(onClick = onPlay),
        ) {
            // 当前曲目：左侧 3dp 强调竖条（草稿 `.qrow.on::before`，top/bottom 各 9dp）。
            // **叠层画、不参与布局**——塞进 Row 里会把标题整体右移，六行就对不齐了。
            if (current) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(vertical = 9.dp)
                        .fillMaxHeight()
                        .width(3.dp)
                        .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = ROW_H_PADDING),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 草稿 .q：两位序号，第四级字色（只承担"这是第几条"，不抢标题）
                Text(
                    text = index.toString().padStart(2, '0'),
                    color = TEXT_4,
                    fontSize = 12.sp,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(INDEX_WIDTH),
                )
                Text(
                    text = item.title.ifBlank { item.mediaId },
                    color = if (current) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (item.artist.isNotBlank()) {
                    // 草稿 .qz：11sp / 第三级字色 / 字距 .06em（之前是 10.5sp 且用了偏亮的第二级色）
                    Text(
                        text = item.artist,
                        color = if (current) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        } else {
                            TEXT_3
                        },
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 96.dp),
                    )
                }
            }
        }
    }
}

/** 草稿 `.qrow` 的行高；行间靠 `Arrangement.spacedBy`，不要塞进行内 padding */
private val ROW_HEIGHT = 48.dp

/** 草稿 `.qlist` 的 gap */
private val ROW_GAP = 6.dp

/** 草稿 `.qlist` 的左右内距 */
private val LIST_H_PADDING = 14.dp

/** 草稿 `.qrow` 的内距 padding:0 12px */
private val ROW_H_PADDING = 12.dp

private val ROW_RADIUS = 12.dp

private val SHEET_RADIUS = 24.dp

/** 序号列定宽：`00`/`99` 等宽，标题左边界才成一条竖线 */
private val INDEX_WIDTH = 20.dp

private val BOTTOM_SPACE = 12.dp
