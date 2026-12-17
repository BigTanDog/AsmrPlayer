package com.localmusic.asmr.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.data.download.DownloadStatus

/**
 * 三态角标的颜色与徽章（PRD §6.3 的颜色语义）。
 *
 * 从 `LocalScreen` 提上来的（S7）：本地目录树与在线作品卡要用**同一枚**标签，
 * 各自复制一份迟早会漂成两种绿。黄色只给「待解压」、绿色只给「本地」，
 * 账号状态（在听/已听）走 `WorkCard.badge` 的灰色，两者不抢。
 */
internal val BADGE_LOCAL = Color(0xFF5FA88A)
internal val BADGE_ZIP = Color(0xFFC9A227)

/**
 * 「无SE」= 这条音频是无效果音版本（R19）。
 *
 * 用一枚**语义红**而不是 M3 的 `colorScheme.error`：深色主题下那个默认值是浅粉
 * （#F2B8B5），贴在 13sp 的文件名后面读起来像"淡紫"，不像警告。
 */
internal val BADGE_NO_SE = Color(0xFFCF6B5E)

/** 小号描边徽章：底色 10% + 边框 35%，与设计稿的 K13 一致 */
@Composable
internal fun StatusTag(text: String, color: Color) {
    Text(
        text = text,
        fontSize = 10.sp,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(7.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * 三态 → 徽章。`UNKNOWN` / `NOT_DOWNLOADED` 不显示任何东西——
 * 「未下载」靠"没有角标"表达，多贴一个灰标签只是噪声。
 */
@Composable
internal fun DownloadBadge(status: DownloadStatus) {
    when (status) {
        DownloadStatus.LOCAL -> StatusTag(stringResource(R.string.download_badge_local), BADGE_LOCAL)
        DownloadStatus.NEED_UNZIP -> StatusTag(stringResource(R.string.download_badge_zip), BADGE_ZIP)
        DownloadStatus.UNKNOWN, DownloadStatus.NOT_DOWNLOADED -> Unit
    }
}
