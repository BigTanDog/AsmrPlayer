package com.localmusic.asmr.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.localmusic.asmr.R
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.ui.theme.FAVORITE_ON
import com.localmusic.asmr.ui.theme.GOLD
import com.localmusic.asmr.ui.theme.TEXT_3

/**
 * 详情页头部（hero 封面 + 标题 + 两行元信息 + 标签），R19 从 `DetailScreen.kt` 拆出。
 *
 * 拆出来的直接原因：`.githooks/pre-commit` 的单文件上限（R19 加了「无SE」提示后超基线），
 * 顺带让 `DetailScreen` 回到 480 行附近（`AGENTS.md` §4 的 600 行硬线）。
 * 这里是**唯一**挂着 `CompositingStrategy.Offscreen` 的地方，别删（G7 上整块文字会不画，坑 39）。
 */
@Composable
internal fun DetailHeader(
    work: WorkDto,
    /** R24：登录后才显示爱心；未登录 / 凭据未读完为 false（PRD FR-A2） */
    showFavorite: Boolean = false,
    /** 任意播放列表包含该作品 = 实心（用户 2026-12-18 口径） */
    favorited: Boolean = false,
    onFavoriteClick: () -> Unit = {},
) {
    // FR-D4：标签超 4 个折叠成「+N」，点一下展开全部；换作品时回到折叠态
    var tagsExpanded by remember(work.id) { mutableStateOf(false) }
    // 必须带离屏图层：LG G7（Android 10）上这一整块文字会被合成器跳过——语义树有节点、
    // 布局也对，就是不出像素；同屏的矩形与 LazyColumn 里的文字正常。强制离屏后恢复正常，
    // 详见 docs/decisions/024-详情头部离屏图层.md 与 HANDOVER 坑 39。
    Column(modifier = Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
        // 设计稿 02 屏 `.hero`：16:9、圆角 16、上距 14、左右 16。
        // 原来是固定的 180dp —— 宽屏上比例会走样，横构图封面还会被切掉一截。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp)
                .aspectRatio(HERO_ASPECT)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.surfaceContainer,
                        )
                    )
                ),
        ) {
            AsyncImage(
                model = work.mainCoverUrl ?: work.samCoverUrl,
                contentDescription = work.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = work.title.orEmpty(),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 24.sp,
            // 草稿 `.dt .h` letter-spacing -.005em
            letterSpacing = (-0.085).sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        // FR-D3 的元信息按草稿拆成两行（`.dt .m1` / `.dt .m2`）：
        // 第一行是"谁做的、多久"，第二行是"口碑与日期"。
        // 原来七项挤在一行 11.5sp 里，等于没有层级，评分也被埋在中间。
        val primaryMeta = buildList {
            work.vas.orEmpty().mapNotNull { it.name }.filter { it.isNotBlank() }
                .takeIf { it.isNotEmpty() }?.let { add(it.joinToString("/")) }
            work.name?.takeIf { it.isNotBlank() }?.let { add(it) }
            if (work.duration > 0) add(fmtDuration(work.duration * 1000))
        }
        if (primaryMeta.isNotEmpty()) {
            Spacer(Modifier.height(9.dp))
            Text(
                text = primaryMeta.joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        // 第二行：评分用琥珀（设计稿 C3 的语义色 `--gold`），其余用第三级灰。
        // R24：这一行右侧固定 16dp 放收藏爱心（文字 weight 自适应屏宽）；没有元信息时也显示爱心
        val secondaryMeta = buildList {
            if (work.dl_count > 0) {
                add(AnnotatedString(stringResource(R.string.detail_meta_downloads, work.dl_count)))
            }
            if (work.rate_average_2dp > 0) {
                add(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = GOLD)) { append("★ ${work.rate_average_2dp}") }
                    }
                )
            }
            if (work.review_count > 0) {
                add(AnnotatedString(stringResource(R.string.detail_meta_reviews, work.review_count)))
            }
            work.release?.takeIf { it.isNotBlank() }?.let { add(AnnotatedString(it)) }
        }
        if (secondaryMeta.isNotEmpty() || showFavorite) {
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (secondaryMeta.isNotEmpty()) {
                    Text(
                        text = buildAnnotatedString {
                            secondaryMeta.forEachIndexed { i, part ->
                                if (i > 0) append(" · ")
                                append(part)
                            }
                        },
                        color = TEXT_3,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (showFavorite) {
                    IconButton(onClick = onFavoriteClick) {
                        Icon(
                            imageVector = if (favorited) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = stringResource(
                                if (favorited) R.string.detail_favorite_on else R.string.detail_favorite_off
                            ),
                            tint = if (favorited) FAVORITE_ON else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                } else {
                    // 不显示爱心时补回右边距，与其它文字行的 16dp 一致（4dp + 12dp）
                    Spacer(Modifier.width(12.dp))
                }
            }
        }

        val tags = work.tags.orEmpty().mapNotNull { it.name }.filter { it.isNotBlank() }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            val shown = if (tagsExpanded) tags else tags.take(4)
            val rest = tags.size - shown.size
            Text(
                text = shown.joinToString("  ") { "#$it" } +
                    if (rest > 0) "  " + stringResource(R.string.detail_tags_more, rest) else "",
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                fontSize = 10.5.sp,
                maxLines = if (tagsExpanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    // 折叠时才可点：展开后点了也没地方收，容易误触
                    .then(
                        if (!tagsExpanded && tags.size > 4) {
                            Modifier.clickable { tagsExpanded = true }
                        } else {
                            Modifier
                        }
                    ),
            )
        }

        Spacer(Modifier.height(12.dp))
    }
}
/** 详情 hero 的宽高比（设计稿 `.hero` 的 `aspect-ratio: 16/9`） */
private const val HERO_ASPECT = 16f / 9f
