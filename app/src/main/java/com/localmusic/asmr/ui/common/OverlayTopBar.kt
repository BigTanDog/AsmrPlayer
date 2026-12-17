package com.localmusic.asmr.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R

/**
 * 二级页统一的顶栏：返回箭头 + 标题（+ 可选的右侧动作）。
 *
 * 提出来有两个原因：
 * 1. 设置 / 收藏 / 播放列表 / 标签流四页原来各写一份，改一次要改四处；
 * 2. **「返回箭头右边的文字在 LG G7 上画不出来」**——真机实测：截图数像素，
 *    标题区域 0 个亮像素；同一行的箭头却正常。这与坑 39 是同一类问题（图层合成），
 *    所以这里统一给整行加离屏图层，别再让每个页面各踩一遍。
 *
 * 标题在用户反馈里是刚需：「上面退回按钮的右边空着也是空着」——不知道自己在哪一页比省那几十 dp 更糟。
 */
@Composable
internal fun OverlayTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            // 坑 39 同款：不加离屏图层时，这块文字在部分机型上被合成器整段跳过
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.detail_back),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}
