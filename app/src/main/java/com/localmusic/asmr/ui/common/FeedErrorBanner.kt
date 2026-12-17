package com.localmusic.asmr.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMessages

/**
 * 列表已有内容、刷新失败时的顶部提示（PRD FR-O8）。
 *
 * 不能走整屏 ErrorState：那会把用户正在看的列表清掉。这里只加一条窄条，
 * 列表保持原位，重试仍走 refresh()。
 */
@Composable
fun FeedErrorBanner(error: ErrorCode, onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f))
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(ErrorMessages.resOf(error)),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 11.5.sp,
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.online_retry), fontSize = 11.5.sp)
        }
    }
}
