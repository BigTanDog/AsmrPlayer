package com.localmusic.asmr.feature.local

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R

/**
 * 本地页顶部那一行：面包屑（可横滚）+ 搜索开关 + 播放全部。
 *
 * 从 `LocalScreen` 拆出来的（R18）：加焦点兜底时该文件越过 20 KB 提交硬线，
 * 按职责把"当前层导航"独立成文件，与列表部分解耦；行为未变。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LocalBreadcrumbs(
    crumbs: List<Crumb>,
    onCrumbClick: (Crumb) -> Unit,
    onLongPressRoot: () -> Unit,
    onSearch: () -> Unit,
    searchOpen: Boolean,
    showPlayAll: Boolean,
    onPlayAll: () -> Unit,
) {
    val scroll = rememberScrollState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .horizontalScroll(scroll)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            crumbs.forEachIndexed { index, crumb ->
                val isCurrent = index == crumbs.lastIndex
                val isRoot = index == 0
                Text(
                    text = crumb.name.ifBlank { stringResource(R.string.local_root_fallback) },
                    fontSize = 12.sp,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .combinedClickable(
                            onClick = { if (!isCurrent) onCrumbClick(crumb) },
                            onLongClick = { if (isRoot) onLongPressRoot() },
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
                if (!isCurrent) {
                    Text(
                        text = "/",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
        IconButton(onClick = onSearch) {
            Icon(
                imageVector = if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                contentDescription = stringResource(R.string.local_search_hint),
                tint = if (searchOpen) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (showPlayAll) {
            TextButton(onClick = onPlayAll) {
                Text(stringResource(R.string.local_play_all), fontSize = 11.sp)
            }
        }
    }
}
