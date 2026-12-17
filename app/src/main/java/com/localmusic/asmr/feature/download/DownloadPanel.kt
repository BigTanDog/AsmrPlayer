package com.localmusic.asmr.feature.download

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.core.fmtSize
import com.localmusic.asmr.data.download.DownloadPlan
import com.localmusic.asmr.feature.detail.DetailGroup
import com.localmusic.asmr.feature.detail.groupLabelRes
import com.localmusic.asmr.ui.common.BADGE_ZIP

/**
 * 下载确认面板（PRD FR-DL1 / §4.6）。
 *
 * 唯一口径：默认勾选**详情页当前 chip**；但它只列「可下载组」
 * （MP3 / WAV / 其他音频 / MP4），当前 chip 是字幕或图片时回退到第一个可下载组。
 * 改选不回写详情页的 chip。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadPanel(
    title: String,
    groups: List<DetailGroup>,
    initial: DetailGroup?,
    planFor: (DetailGroup) -> DownloadPlan?,
    /** chip 上的条数。**必须传**：漏传会让 `%1$d` 原样显示成「MP3 %1$d」（R19 修） */
    countFor: (DetailGroup) -> Int,
    availableBytes: () -> Long,
    onStart: (DetailGroup) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selected by remember { mutableStateOf(initial ?: groups.firstOrNull()) }
    val plan = selected?.let(planFor)
    val required = (plan?.bytesTotal ?: 0L) * 2
    val enough = required == 0L || availableBytes() >= required

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(
                text = stringResource(R.string.download_panel_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 2,
                modifier = Modifier.padding(top = 4.dp),
            )

            if (groups.isEmpty()) {
                Text(
                    text = stringResource(R.string.download_panel_no_audio_new),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 14.dp),
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    groups.forEach { group ->
                        GroupChip(
                            text = stringResource(groupLabelRes(group), countFor(group)),
                            selected = group == selected,
                            onClick = { selected = group },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (plan != null) {
                Text(
                    text = stringResource(
                        R.string.download_panel_summary,
                        plan.sources.size,
                        if (plan.bytesTotal > 0) fmtSize(plan.bytesTotal) else "—",
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 13.sp,
                )
                // 字幕按"与所选音频同名"筛过（2026-11-04 用户口径）：把筛掉的条数说出来，
                // 否则用户会以为字幕漏下了
                if (plan.subtitlesSkipped > 0) {
                    Text(
                        text = stringResource(
                            R.string.download_panel_subtitle_skipped,
                            plan.subtitlesSkipped,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (!enough) {
                    Text(
                        text = stringResource(
                            R.string.download_panel_no_space,
                            fmtSize(required),
                            fmtSize(availableBytes()),
                        ),
                        color = BADGE_ZIP,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            Button(
                onClick = { selected?.let(onStart) },
                // 没有可下载的组就没什么可建任务：按钮禁用，文案说明原因（别写"将只下载字幕与图片"）
                enabled = plan != null && !plan.isEmpty && enough && groups.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 28.dp)
                    .height(46.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(stringResource(R.string.download_panel_start), fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun GroupChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent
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
        )
    }
}
