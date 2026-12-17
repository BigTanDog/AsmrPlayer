package com.localmusic.asmr.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R

/**
 * 登录后才出现的两个个人内容入口（PRD FR-A2 / FR-A3）。
 *
 * 传 null 表示"不展示"——未登录与 `AuthState.Unknown` 都走这条，
 * 因此**不存在"未登录点入口"的分支**，也就不需要任何登录引导（FR-A2 明令不许弹）。
 */
data class PersonalEntries(
    val userName: String?,
    val onOpenCollection: () -> Unit,
    val onOpenPlaylists: () -> Unit,
)

/**
 * 在线作品流 / 标签内作品流共用的 chips 行（PRD §5.2）。
 *
 * 排序三档与「中文字幕」的语义由调用方决定：
 * - 在线页：都能点；
 * - 标签内作品流：**全部传 false**（标签有自己的固定顺序，筛选对它无意义，见草稿第 7 屏）。
 *
 * 排序类与入口类之间有一条 1dp 竖线——那是 PRD 里写明的"两类不同职责"的视觉分隔。
 */
@Composable
internal fun FeedChipsRow(
    selectedOrder: Int,
    orderEnabled: Boolean,
    subtitleOnly: Boolean,
    subtitleEnabled: Boolean,
    personal: PersonalEntries?,
    onOrder: (Int) -> Unit,
    onSubtitle: () -> Unit,
    hint: String? = null,
    /**
     * 是否显示「热门 / 推荐」两档（R21，下标 3 / 4）。
     *
     * 只有在线首页显示：它们走官方榜单接口（api/recommender 下的两个），
     * 标签内的作品流有自己的固定顺序，加进去没有意义（与排序三档同理）。
     */
    recommendEnabled: Boolean = false,
) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChipText(
            text = stringResource(R.string.online_order_latest),
            selected = selectedOrder == 0,
            enabled = orderEnabled,
            onClick = { onOrder(0) },
        )
        FilterChipText(
            text = stringResource(R.string.online_order_hot),
            selected = selectedOrder == 1,
            enabled = orderEnabled,
            onClick = { onOrder(1) },
        )
        FilterChipText(
            text = stringResource(R.string.online_order_rated),
            selected = selectedOrder == 2,
            enabled = orderEnabled,
            onClick = { onOrder(2) },
        )
        if (recommendEnabled) {
            // R21：官方榜单两档，与上面三档同属"选一个列表"，所以挨着放、共用 enabled
            FilterChipText(
                text = stringResource(R.string.online_order_popular),
                selected = selectedOrder == 3,
                enabled = orderEnabled,
                onClick = { onOrder(3) },
            )
            FilterChipText(
                text = stringResource(R.string.online_order_recommend),
                selected = selectedOrder == 4,
                enabled = orderEnabled,
                onClick = { onOrder(4) },
            )
        }
        FilterChipText(
            text = stringResource(R.string.online_subtitle_only),
            selected = subtitleOnly,
            enabled = subtitleEnabled,
            onClick = onSubtitle,
        )

        if (hint != null) {
            Text(
                text = hint,
                fontSize = 9.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
            )
        }

        if (personal != null) {
            Box(
                Modifier
                    .width(1.dp)
                    .height(14.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
            )
            FilterChipText(
                text = stringResource(R.string.personal_collection),
                selected = false,
                onClick = personal.onOpenCollection,
            )
            FilterChipText(
                text = stringResource(R.string.personal_playlists),
                selected = false,
                onClick = personal.onOpenPlaylists,
            )
        }
    }
}
