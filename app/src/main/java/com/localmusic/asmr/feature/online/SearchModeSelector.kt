package com.localmusic.asmr.feature.online

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R

/**
 * 搜索框左侧的「模式 + ▾」（R20）。
 *
 * 占了原来装饰用放大镜的位置：点开列出 关键词 / 标签 / 低愿力 / 社团 / 声优 五档，
 * 选中后由 `OnlineViewModel.setMode` 按当前输入立刻重搜一次。
 *
 * 文案短是刻意的：`OutlinedTextField` 的 leadingIcon 槽只有内容宽度，
 * 写「低愿力标签」四个字会把输入框的文字挤窄。
 */
@Composable
internal fun SearchModeSelector(
    mode: SearchMode,
    onSelect: (SearchMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val desc = stringResource(R.string.online_mode_desc)

    // 菜单锚在 Row 上：DropdownMenu 会相对它弹在下方
    Row(Modifier.semantics { contentDescription = desc }) {
        Row(
            modifier = Modifier
                .clickable { expanded = true }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(mode.labelRes),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SearchMode.entries.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(item.labelRes),
                            fontSize = 12.5.sp,
                            color = if (item == mode) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    },
                )
            }
        }
    }
}
