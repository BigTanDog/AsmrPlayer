package com.localmusic.asmr.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 一行里的纯文字 chip（在线页的排序/字幕、个人内容入口共用）。
 *
 * 从 `OnlineScreen` 的 private 函数提上来的：收藏页、标签流页都要用同一套样式，
 * 复制一份的后果是"同一个 chip 在三个页面长得不一样"。
 */
@Composable
internal fun FilterChipText(
    text: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        fontSize = 11.sp,
        // 选中是「更亮的底 + 主文字」，不是蓝底（设计稿 .tg button.on / .tabs b.on）
        color = when {
            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
            selected -> MaterialTheme.colorScheme.onBackground
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(
                when {
                    selected && enabled -> MaterialTheme.colorScheme.surfaceContainerHighest
                    enabled -> MaterialTheme.colorScheme.surfaceContainer
                    else -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}
