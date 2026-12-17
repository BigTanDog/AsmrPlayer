package com.localmusic.asmr.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.localmusic.asmr.R
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.data.download.DownloadStatus
import com.localmusic.asmr.data.remote.dto.WorkDto

/**
 * 作品卡片：在线作品流、收藏、标签内作品流**共用一份**。
 *
 * 原先它是 `OnlineScreen` 里的 private 函数。收藏页要"样式与在线作品流一致"（PRD FR-A5），
 * 复制一份必然两边漂移——所以提上来，改样式只需要动这里。
 *
 * [badge] 是行尾的灰色小标签（「在听」这类账号状态，PRD §6.3 规定只能用灰，不占绿/黄）。
 * [status] 是三态角标（本地 / 待解压），用绿/黄，与 [badge] 并列但语义不同——
 * 前者是"文件在不在这台设备上"，后者是"账号里的状态"。
 */
@Composable
internal fun WorkCard(
    work: WorkDto,
    onClick: () -> Unit,
    badge: String? = null,
    status: DownloadStatus = DownloadStatus.UNKNOWN,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            // 设计稿 .wc 有一圈 --hair 细描边：卡片层与页面底只差两档，没有描边会糊在一起
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = work.thumbnailCoverUrl ?: work.mainCoverUrl,
                contentDescription = work.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = work.title.orEmpty(),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildMeta(work),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = work.tags.orEmpty().take(3).mapNotNull { it.name }.joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (status != DownloadStatus.UNKNOWN && status != DownloadStatus.NOT_DOWNLOADED) {
            Spacer(Modifier.width(8.dp))
            DownloadBadge(status)
        }
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = badge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** 社团 · 时长 · ★评分 · 字幕。文案不进代码（TDD §11.9） */
@Composable
internal fun buildMeta(work: WorkDto): String {
    val parts = mutableListOf<String>()
    work.name?.takeIf { it.isNotBlank() }?.let { parts += it }
    if (work.duration > 0) parts += fmtDuration(work.duration * 1000)
    if (work.rate_average_2dp > 0) parts += "★ ${work.rate_average_2dp}"
    if (work.has_subtitle) parts += stringResource(R.string.online_tag_subtitle)
    return parts.joinToString(" · ")
}
