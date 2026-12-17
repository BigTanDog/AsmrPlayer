package com.localmusic.asmr.feature.local

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.core.fmtDuration
import com.localmusic.asmr.core.fmtSize
import com.localmusic.asmr.data.local.LocalEntry
import com.localmusic.asmr.data.local.MediaKind
import com.localmusic.asmr.feature.image.ImageRef
import com.localmusic.asmr.playback.PlaybackIds
import com.localmusic.asmr.ui.common.BADGE_LOCAL
import com.localmusic.asmr.ui.common.BADGE_ZIP
import com.localmusic.asmr.ui.common.StatusTag
import com.localmusic.asmr.ui.common.clearFocusOnTapOutside
import coil.compose.AsyncImage
import com.localmusic.asmr.data.local.isWorkDirectory

private const val UNKNOWN_SIZE = "—"
private const val UNKNOWN_DURATION = "--:--"

@Composable
fun LocalScreen(
    viewModel: LocalViewModel,
    /** 当前播放项 / 位置：只有本地那首才显示「已播 / 总时长」（R3 反馈 #5） */
    playingMediaId: String? = null,
    positionMs: Long = 0L,
    /** 点图片行：把**当前层**的图片一起交出去，查看器要能左右滑（S7） */
    onOpenImage: (List<ImageRef>, Int) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var showChangeRoot by remember { mutableStateOf(false) }
    // 目录内搜索框的布局坐标：点框外任何地方都交还焦点（R18，见 ui/common/FocusDismiss.kt）
    var searchField by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.onRootPicked(uri)
        }
    }

    BackHandler(enabled = state.canGoBack) { viewModel.goBack() }

    if (state.phase == LocalPhase.NO_PERMISSION) {
        NoPermissionState(message = state.message, onPick = { picker.launch(null) }, modifier = modifier)
        return
    }

    Column(modifier = modifier.fillMaxSize().clearFocusOnTapOutside { searchField }) {
        if (state.crumbs.isNotEmpty()) {
            LocalBreadcrumbs(
                crumbs = state.crumbs,
                onCrumbClick = viewModel::navigateTo,
                onLongPressRoot = { showChangeRoot = true },
                onSearch = viewModel::toggleSearch,
                searchOpen = state.searchOpen,
                showPlayAll = state.entries.any { it.kind == MediaKind.AUDIO },
                onPlayAll = viewModel::playAll,
            )
        }

        // 目录内搜索（PRD FR-L8）：只过滤当前层，不做全盘搜索
        if (state.searchOpen) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .onGloballyPositioned { searchField = it },
                placeholder = { Text(stringResource(R.string.local_search_hint), fontSize = 12.sp) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setQuery("") }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.local_search_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        }

        if (state.phase == LocalPhase.LOADING && state.entries.isNotEmpty()) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.phase == LocalPhase.EMPTY && state.searching -> SearchEmptyState()

                state.phase == LocalPhase.EMPTY -> EmptyState(message = state.message)

                state.entries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }

                state.visible.isEmpty() -> SearchEmptyState()

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.visible, key = { it.docId }) { entry ->
                        LaunchedEffect(entry.docId) { viewModel.ensureMeta(entry) }
                        val playing = playingMediaId != null && playingMediaId == PlaybackIds.local(entry.docId)
                        EntryRow(
                            entry = entry,
                            playing = playing,
                            positionMs = if (playing) positionMs else 0L,
                            onClick = {
                                when (entry.kind) {
                                    MediaKind.AUDIO -> viewModel.playEntry(entry)
                                    MediaKind.IMAGE -> {
                                        val images = viewModel.layerImages()
                                        val index = images.indexOfFirst { it.key == entry.docId }
                                            .takeIf { it >= 0 } ?: 0
                                        if (images.isNotEmpty()) onOpenImage(images, index)
                                    }
                                    // FR-L9：zip 只列出来，不自动解压；点它必须给反馈，不能没反应
                                    MediaKind.ARCHIVE -> Toast.makeText(
                                        context,
                                        R.string.local_archive_hint,
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    else -> viewModel.openFolder(entry)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showChangeRoot) {
        AlertDialog(
            onDismissRequest = { showChangeRoot = false },
            title = { Text(stringResource(R.string.local_change_root_title)) },
            text = {
                Column {
                    state.roots.forEach { root ->
                        val active = root.key == state.activeRootKey
                        Text(
                            text = (root.name.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.local_root_fallback)) +
                                if (active) "  ✓" else "",
                            color = if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    showChangeRoot = false
                                    viewModel.switchRoot(root.key)
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.local_change_root_desc),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showChangeRoot = false
                    picker.launch(null)
                }) {
                    Text(stringResource(R.string.local_change_root_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangeRoot = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SearchEmptyState() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.local_search_empty),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun EntryRow(entry: LocalEntry, playing: Boolean, positionMs: Long, onClick: () -> Unit) {
    // 文件夹进下一层，音频起播，图片进全屏查看器，zip 只提示先解压；字幕只展示（S7 / FR-L9）
    val clickable = entry.kind == MediaKind.FOLDER ||
        entry.kind == MediaKind.AUDIO ||
        entry.kind == MediaKind.IMAGE ||
        entry.kind == MediaKind.ARCHIVE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            // 新配色下卡片与页面底只差一档，靠 1dp 描边分层（设计稿 .frow 的 hair）
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(entry.kind, entry.coverUri)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = metaText(entry, playing, positionMs),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        EntryBadge(entry)
    }
}

@Composable
private fun Cover(kind: MediaKind, coverUri: String?) {
    // 有图就先上图（R3 反馈 #4）：作品文件夹/音频用作品封面，图片行用它自己的缩略图
    if (coverUri != null) {
        AsyncImage(
            model = coverUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
        return
    }
    val glyph = when (kind) {
        MediaKind.FOLDER -> "▤"
        MediaKind.AUDIO -> "♪"
        MediaKind.ARCHIVE -> "▣"
        MediaKind.IMAGE -> "▧"
        MediaKind.SUBTITLE -> "▭"
        else -> "·"
    }
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = glyph, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun metaText(entry: LocalEntry, playing: Boolean, positionMs: Long): String = when (entry.kind) {
    MediaKind.FOLDER -> {
        val count = entry.childCount
        if (count == null) {
            UNKNOWN_SIZE
        } else {
            stringResource(
                R.string.local_meta_folder,
                count,
                entry.totalSizeBytes?.let { fmtSize(it) } ?: UNKNOWN_SIZE,
            )
        }
    }

    // 正在播的那首显示「已播 / 总时长」，其余只显示总时长（R3 反馈 #5）
    MediaKind.AUDIO -> {
        val total = entry.durationMs?.let { fmtDuration(it) } ?: UNKNOWN_DURATION
        if (playing && positionMs > 0) fmtDuration(positionMs) + " / " + total else total
    }
    MediaKind.ARCHIVE -> stringResource(R.string.local_archive_hint)
    MediaKind.IMAGE -> stringResource(R.string.local_meta_image, fmtSize(entry.sizeBytes))
    MediaKind.SUBTITLE -> stringResource(R.string.local_meta_subtitle, fmtSize(entry.sizeBytes))
    else -> ""
}

@Composable
private fun EntryBadge(entry: LocalEntry) {
    // 颜色与徽章样式的唯一出处（S7 提到 ui/common，作品卡片复用同一枚）
    when {
        entry.kind == MediaKind.ARCHIVE -> StatusTag(stringResource(R.string.badge_zip), BADGE_ZIP)
        entry.kind == MediaKind.FOLDER && isWorkDirectory(entry.name) ->
            StatusTag(stringResource(R.string.badge_local), BADGE_LOCAL)

        else -> Unit
    }
}

@Composable
private fun NoPermissionState(message: ErrorCode?, onPick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "⌸", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.local_no_permission_title),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 13.5.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.local_no_permission_desc),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.5.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = onPick) {
            Text(text = stringResource(R.string.local_pick_folder), fontSize = 12.5.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.local_no_permission_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            fontSize = 10.5.sp,
        )
        if (message == ErrorCode.PERMISSION_LOST) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(ErrorMessages.resOf(ErrorCode.PERMISSION_LOST)),
                color = BADGE_ZIP,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun EmptyState(message: ErrorCode?) {
    val title = when (message) {
        ErrorCode.FOLDER_MISSING -> R.string.local_folder_missing_title
        ErrorCode.LOAD_FAILED -> R.string.local_load_failed_title
        else -> R.string.local_empty_title
    }
    val desc = when (message) {
        ErrorCode.FOLDER_MISSING -> R.string.local_folder_missing_desc
        ErrorCode.LOAD_FAILED -> R.string.error_load_failed
        else -> R.string.local_empty_desc
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "▤", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(title),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 13.5.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(desc),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.5.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
    }
}
