package com.localmusic.asmr.feature.image

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import com.localmusic.asmr.R
import com.localmusic.asmr.appContainer
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.data.download.ZipNames
import com.localmusic.asmr.ui.common.blockTouchesBelow
import com.localmusic.asmr.ui.common.standaloneLayer
import com.localmusic.asmr.ui.theme.GOLD
import kotlinx.coroutines.launch
import java.io.File

/** 待保存的东西：在线图是 file，本地图是 source uri。两者互斥。 */
private data class PendingSave(val file: File?, val source: Uri?, val name: String)

/**
 * 全屏图片查看器（S7 计划 §4.1 / §5.2）。
 *
 * 只做四件事：全屏看、左右滑、双指缩放、下滑退出；长按出动作条。
 * 没有标题栏、没有工具栏——用户明确说"这块不用做什么 UI"。
 *
 * 手势归属：
 * - 1 倍：pager 可滑 + 纵向下滑退出 + 长按；图片层**不消费**单指事件
 * - 放大：pager 锁死 + 单指平移 + 长按；纵向下滑不生效（`dismissDrag` 整段不挂）
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageViewerScreen(
    items: List<ImageRef>,
    startIndex: Int,
    onClose: () -> Unit,
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val context = LocalContext.current
    val saver = context.appContainer.imageSaver
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onClose)

    val pagerState = rememberPagerState(
        initialPage = startIndex.coerceIn(0, items.lastIndex),
        pageCount = { items.size },
    )
    val scaleState = remember { mutableFloatStateOf(1f) }
    val offsetState = remember { mutableStateOf(Offset.Zero) }
    var actionsVisible by remember { mutableStateOf(false) }

    // 保存相关
    var saving by remember { mutableStateOf(false) }
    var savedBytes by remember { mutableStateOf(0L) }
    var saveError by remember { mutableStateOf<ErrorCode?>(null) }
    var pending by remember { mutableStateOf<PendingSave?>(null) }

    val dismissOffset = remember { Animatable(0f) }
    val thresholdPx = with(LocalDensity.current) { ViewerGestures.DISMISS_THRESHOLD_DP.dp.toPx() }
    // derivedStateOf：捏合时 scale 每帧都变，直接读它会让整页（pager/页码/动作条）每帧重组
    val zoomed by remember { derivedStateOf { ViewerGestures.isZoomed(scaleState.floatValue) } }

    // 换页必须复位：否则从放大状态滑走（此处滑不动）再回来，图还停在放大位置
    LaunchedEffect(pagerState.currentPage) {
        scaleState.floatValue = 1f
        offsetState.value = Offset.Zero
        actionsVisible = false
        saveError = null
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/*")
    ) { uri ->
        val request = pending
        pending = null
        if (uri == null || request == null) {
            request?.file?.let { saver.discard(it) }
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val result = when {
                request.file != null -> saver.commit(request.file, uri)
                request.source != null -> saver.copyFrom(request.source, uri)
                else -> Result.failure(IllegalStateException("没有可保存的源"))
            }
            result.fold(
                onSuccess = { Toast.makeText(context, R.string.image_viewer_saved, Toast.LENGTH_SHORT).show() },
                onFailure = { saveError = ErrorCode.SAVE_FAILED },
            )
        }
    }

    val current = items.getOrNull(pagerState.currentPage.coerceIn(0, items.lastIndex)) ?: items.first()

    fun startSave() {
        saveError = null
        val name = ZipNames.sanitizeFile(current.title.ifBlank { "image.jpg" })
        if (current.isLocal) {
            // 已经在本地：不下载，直接选目标位置后流对拷
            pending = PendingSave(file = null, source = current.model.toUri(), name = name)
            saveLauncher.launch(name)
            return
        }
        val url = current.downloadUrl ?: current.model
        scope.launch {
            saving = true
            savedBytes = 0L
            val (file, error) = saver.download(url, name, current.sizeBytes) { savedBytes = it }
            saving = false
            if (file == null) {
                saveError = error ?: ErrorCode.DOWNLOAD_FAILED
                return@launch
            }
            pending = PendingSave(file = file, source = null, name = name)
            saveLauncher.launch(name)
        }
    }

    // 1 倍才挂下滑退出。放大后纵向手势归平移，不能同时存在（会互相抢事件）
    val dismissDrag = if (!zoomed) {
        Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = {
                    if (ViewerGestures.shouldDismiss(scaleState.floatValue, dismissOffset.value, thresholdPx)) {
                        onClose()
                    } else {
                        scope.launch { dismissOffset.animateTo(0f, tween(180)) }
                    }
                },
                onDragCancel = { scope.launch { dismissOffset.animateTo(0f, tween(180)) } },
            ) { change, dragAmount ->
                if (dragAmount > 0f || dismissOffset.value > 0f) {
                    change.consume()
                    scope.launch { dismissOffset.snapTo((dismissOffset.value + dragAmount).coerceAtLeast(0f)) }
                }
            }
        }
    } else {
        Modifier
    }

    Box(Modifier.fillMaxSize().background(Color.Black).blockTouchesBelow().standaloneLayer()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = dismissOffset.value
                    alpha = ViewerGestures.backdropAlpha(dismissOffset.value, thresholdPx)
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.image_viewer_close),
                        tint = Color.White.copy(alpha = 0.85f),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (items.size > 1) {
                    Text(
                        text = stringResource(
                            R.string.image_viewer_counter,
                            pagerState.currentPage + 1,
                            items.size,
                        ),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !zoomed,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(dismissDrag)
                    // 点一下收动作条；长按出动作条（挂在 pager 外层，与缩放手势是不同节点）
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { actionsVisible = false },
                            onLongPress = { actionsVisible = true },
                        )
                    },
            ) { page ->
                val item = items[page]
                ZoomableImage(
                    model = item.model,
                    description = item.title,
                    scaleState = scaleState,
                    offsetState = offsetState,
                    // 只有当前页挂手势：非当前页挂上会跟 pager 抢事件
                    interactive = page == pagerState.currentPage,
                )
            }

            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }

        AnimatedVisibility(
            visible = actionsVisible,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp),
        ) {
            ActionBar(
                local = current.isLocal,
                saving = saving,
                progressBytes = savedBytes,
                totalBytes = current.sizeBytes,
                error = saveError,
                onSave = ::startSave,
                onDismiss = { actionsVisible = false },
            )
        }
    }
}

/**
 * 长按动作条（设计稿没有这一屏，沿用 v4 的悬浮层语言：`--l2` 底 + 1px 暖白描边 + 14 圆角）。
 *
 * 只放一个主动作，不加"关闭"按钮——点图片任意处就收起，多一个按钮反而要瞄准。
 */
@Composable
private fun ActionBar(
    local: Boolean,
    saving: Boolean,
    progressBytes: Long,
    totalBytes: Long,
    error: ErrorCode?,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, Color(0x1CFFF6EB), shape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when {
            saving -> {
                val percent = if (totalBytes > 0) (progressBytes * 100 / totalBytes) else 0
                Text(
                    text = stringResource(R.string.image_viewer_saving, percent),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }

            error != null -> {
                Text(
                    text = stringResource(ErrorMessages.resOf(error)),
                    color = GOLD,
                    fontSize = 11.5.sp,
                    modifier = Modifier
                        .width(196.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
                BarAction(text = stringResource(R.string.action_retry), onClick = onSave)
            }

            else -> {
                BarAction(
                    text = stringResource(
                        if (local) R.string.image_viewer_save_copy else R.string.image_viewer_save
                    ),
                    onClick = onSave,
                )
                BarAction(text = stringResource(R.string.image_viewer_close), onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun BarAction(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text = text, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
    }
}
