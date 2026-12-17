package com.localmusic.asmr.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.ui.common.DownloadIcon

/**
 * 顶部双段控件 + 右侧动作区（PRD §5.2：**不使用底部导航栏、侧边抽屉或汉堡菜单**）。
 *
 * 从 `MainActivity.kt` 拆出来的：那边只剩 Activity 本体，四个"当前在哪个界面"的状态
 * 与页面挂载都在 `ShellScreen.kt`，各自都在 400 行以内（AGENTS §4）。
 */

internal const val TAB_LOCAL = 0
internal const val TAB_ONLINE = 1

@Composable
internal fun TopBar(
    tab: Int,
    onSelect: (Int) -> Unit,
    showRefresh: Boolean,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    /** 有下载任务时才出现的入口。[hasDownloadTasks] 决定显示（含已完成），[downloadCount] 只做进行中的角标数字 */
    hasDownloadTasks: Boolean = false,
    downloadCount: Int = 0,
    onDownloads: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SegmentedTabs(tab = tab, onSelect = onSelect)
        Spacer(Modifier.weight(1f))
        if (showRefresh) {
            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.action_refresh),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (hasDownloadTasks) {
            Box(contentAlignment = Alignment.TopEnd) {
                IconButton(onClick = onDownloads) {
                    DownloadIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (downloadCount > 0) {
                    Text(
                        text = downloadCount.toString(),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 9.5.sp,
                        modifier = Modifier.padding(top = 8.dp, end = 6.dp),
                    )
                }
            }
        }
        IconButton(onClick = onSettings) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = stringResource(R.string.action_settings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SegmentedTabs(tab: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .width(180.dp)
            .clip(shape)
            // 设计稿 .seg：底用 --l1 卡片层 + 一圈细描边
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(3.dp),
    ) {
        Segment(label = stringResource(R.string.tab_local), selected = tab == TAB_LOCAL) {
            onSelect(TAB_LOCAL)
        }
        Segment(label = stringResource(R.string.tab_online), selected = tab == TAB_ONLINE) {
            onSelect(TAB_ONLINE)
        }
    }
}

@Composable
private fun RowScope.Segment(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .weight(1f)
            .height(30.dp)
            .clip(RoundedCornerShape(13.dp))
            // 选中＝--l3 底 + --t1 字（设计稿 .tabs b.on），不是蓝底
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) {
                MaterialTheme.colorScheme.onBackground
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontSize = 13.sp,
        )
    }
}
