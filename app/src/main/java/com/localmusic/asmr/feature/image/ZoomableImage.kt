package com.localmusic.asmr.feature.image

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.localmusic.asmr.R
import com.localmusic.asmr.ui.theme.TEXT_3

/**
 * 可缩放的一页图。
 *
 * **必须显式 `Size.ORIGINAL`**：`AsyncImage` 默认按布局尺寸解码，拿到的是一张"屏幕分辨率"的小图，
 * 双指放到 4 倍就是一片马赛克——"全尺寸查看"直接名不副实。
 *
 * ## 手势为什么要自己写循环
 *
 * `detectTransformGestures` **单指**拖动超过 touch slop 也会 consume。挂在图片上，
 * 横向翻页与下滑退出就永远收不到事件（S7 计划 §5.2 的核心坑）。
 * 而完全不挂又收不到"从 1 倍捏到 2 倍"这个动作。
 *
 * 所以这里自己等指针事件：**双指必接管；单指只在已放大时接管**，其余一律不消费，
 * 让上层（pager / 下滑退出）拿到。`scaleState` 用 `MutableState` 而不是传值，
 * 是为了手势里读到的永远是**当前**缩放比，而不是首次组合时那份快照。
 */
@Composable
internal fun ZoomableImage(
    model: String,
    description: String?,
    scaleState: MutableFloatState,
    offsetState: MutableState<Offset>,
    interactive: Boolean,
    modifier: Modifier = Modifier,
) {
    var failed by remember(model) { mutableStateOf(false) }
    var container by remember { mutableStateOf(IntSize.Zero) }

    val gestures = if (interactive) {
        Modifier
            .onSizeChanged { container = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        val takeover = pressed >= 2 || ViewerGestures.isZoomed(scaleState.floatValue)
                        if (takeover) {
                            applyTransform(event, scaleState, offsetState, container)
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    } else {
        Modifier
    }

    Box(
        modifier = modifier.fillMaxSize().then(gestures),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(text = "▧", fontSize = 28.sp, color = TEXT_3)
                Text(
                    text = stringResource(R.string.image_viewer_load_failed),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        } else {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(model)
                    .size(Size.ORIGINAL)
                    // 原图几百 KB 起步，淡入只会让"点开"显得更慢
                    .crossfade(false)
                    .build(),
                contentDescription = description,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scaleState.floatValue
                        scaleY = scaleState.floatValue
                        translationX = offsetState.value.x
                        translationY = offsetState.value.y
                    },
                loading = { Box(Modifier.fillMaxSize().background(Color.Transparent)) },
                error = { failed = true },
            )
        }
    }
}

/** 缩放/平移的落点。抽成函数是因为它要在手势循环里被调，闭包不能持有过期的 scale 快照。 */
private fun applyTransform(
    event: PointerEvent,
    scaleState: MutableFloatState,
    offsetState: MutableState<Offset>,
    container: IntSize,
) {
    val zoom = event.calculateZoom()
    val pan = event.calculatePan()
    if (zoom == 1f && pan == Offset.Zero) return

    val current = scaleState.floatValue
    val next = (current * zoom).coerceIn(1f, ViewerGestures.MAX_SCALE)
    val ratio = if (current <= 0f) 1f else next / current
    val maxX = (container.width * (next - 1f) / 2f).coerceAtLeast(0f)
    val maxY = (container.height * (next - 1f) / 2f).coerceAtLeast(0f)

    scaleState.floatValue = next
    offsetState.value = Offset(
        x = ((offsetState.value.x + pan.x) * ratio).coerceIn(-maxX, maxX),
        y = ((offsetState.value.y + pan.y) * ratio).coerceIn(-maxY, maxY),
    )
    event.changes.forEach { if (it.positionChanged()) it.consume() }
}
