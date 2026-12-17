package com.localmusic.asmr.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.ui.common.BADGE_NO_SE
import com.localmusic.asmr.ui.theme.TEXT_3
import com.localmusic.asmr.ui.theme.TEXT_4

/**
 * 详情页的一条音轨 / 字幕行（设计稿 02 屏的 `.panel` + `.row`）。
 *
 * **为什么从 `DetailScreen.kt` 拆出来**：整块面板的结构比"一行一张卡"复杂（见下），
 * 留在 DetailScreen 里会把那个文件推向 600 行硬线（`AGENTS.md §4`）。
 *
 * **一块面板装多行**（K6：音轨 / 目录 / 设置都从"逐行独立卡片"改成"单容器 + 1px 分隔线"）：
 * 行仍是 `LazyColumn` 的独立 item（保住惰性），观感靠三件事拼出来——
 * 1. 只有首行给上圆角、末行给下圆角，中间行是直角；
 * 2. 每行左右各画一条 1px 竖线，纵向连起来就是面板的两侧边框；
 * 3. 非末行画一条 1px 底线当分隔线，末行不画。
 *
 * 底色**先铺不透明 L1 再叠当前项高亮**：只用半透明色时，滚动时下面那层会透出来
 * （与队列行同一个坑，HANDOVER 坑 16）。
 */
@Composable
internal fun TrackRow(
    index: Int,
    track: FlatTrack,
    /** 这一条是不是播放器**当前**那一首（`PlaybackIds.isCurrentRemote` 判的，R9） */
    playing: Boolean,
    /**
     * 这一条是不是"无效果音"版本（R19：行尾挂一枚红「无SE」）。
     *
     * 2026-11-21 之前这个位置是 FR-D6 的「词」标记，用户要求取消——
     * 有字幕这件事在行尾挂个 9sp 的字反而看不出来，位置让给更影响收听的「无SE」。
     */
    noSe: Boolean,
    /** 面板首行：给上圆角 + 上边框 */
    first: Boolean,
    /** 面板末行：给下圆角，且不画底线 */
    last: Boolean,
    /** null = 这条没有可用地址（TDD §14），置灰而不是"看着能点" */
    onClick: (() -> Unit)?,
) {
    val playable = onClick != null
    val shape = RoundedCornerShape(
        topStart = if (first) PANEL_RADIUS else 0.dp,
        topEnd = if (first) PANEL_RADIUS else 0.dp,
        bottomStart = if (last) PANEL_RADIUS else 0.dp,
        bottomEnd = if (last) PANEL_RADIUS else 0.dp,
    )
    val hair = MaterialTheme.colorScheme.outline

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_PADDING)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .background(if (playing) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
            .drawBehind {
                val w = 1.dp.toPx()
                // 左右竖线：每行各画一段，纵向连成面板的左右边框
                drawLine(hair, Offset(w / 2f, 0f), Offset(w / 2f, size.height), w)
                drawLine(hair, Offset(size.width - w / 2f, 0f), Offset(size.width - w / 2f, size.height), w)
                if (first) drawLine(hair, Offset(0f, w / 2f), Offset(size.width, w / 2f), w)
                // 分隔线：末行不画（草稿 `.row:last-child{border-bottom:0}`）
                if (!last) {
                    drawLine(hair, Offset(0f, size.height - w / 2f), Offset(size.width, size.height - w / 2f), w)
                }
            }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .height(ROW_HEIGHT)
            .padding(horizontal = ROW_H_PADDING),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        // `.row .n`：序号 12sp / 第四级字色，定宽 22dp 让标题左边界成一条竖线
        Text(
            text = index.toString().padStart(2, '0'),
            color = when {
                playing -> MaterialTheme.colorScheme.primary
                !playable -> TEXT_4.copy(alpha = 0.35f)
                else -> TEXT_4
            },
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.width(INDEX_WIDTH),
        )
        Text(
            text = track.title,
            color = when {
                playing -> MaterialTheme.colorScheme.onBackground
                !playable -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (noSe) {
            Text(
                text = stringResource(R.string.detail_no_se_badge),
                color = BADGE_NO_SE,
                fontSize = 9.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(BADGE_NO_SE.copy(alpha = 0.15f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        if (track.durationMs > 0) {
            Text(
                text = fmtDuration(track.durationMs),
                color = TEXT_3,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
        if (track.size > 0 && track.durationMs <= 0) {
            Text(
                text = "${track.size / 1024} KB",
                color = TEXT_3,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
        if (playing) {
            Box(
                Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

/** 草稿 `.row` 行高 52dp */
private val ROW_HEIGHT = 52.dp

/** 草稿 `.panel` 圆角 16 */
private val PANEL_RADIUS = 16.dp

/** 页面边距：面板左右各 16dp */
private val PAGE_PADDING = 16.dp

/** 行内左右内距（草稿 `.row` padding:0 14px） */
private val ROW_H_PADDING = 14.dp

/** 序号列宽（草稿 `.row .n` width:22px） */
private val INDEX_WIDTH = 22.dp
