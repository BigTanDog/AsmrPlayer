package com.localmusic.asmr.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp

/**
 * 播放页的细线进度条。
 *
 * 为什么不用 Material3 的 `Slider`：它的触摸区有 43dp 高、且轨道"点哪跳哪"，
 * 视觉上只是一条细线，用户点看似空白的区域（实测 y=1900 命中、y=1800 不命中）
 * 会直接把进度拉到点击处，落到右端就会触发"播完自动下一首"，表现为跳到别的作品。
 *
 * 这里的约束：
 * - 触摸区只有 [PROGRESS_TOUCH] 高，且与视觉线居中对齐；
 * - **点击也能跳**（用户 2026-11-02 反馈："现在只能拉，之前点一下就能跳"——S6 当时一刀切禁掉点击过头了）：
 *   点在哪就 seek 到哪；拖动仍然是"拖动中预览、松手才 seek"；
 * - 拖动过程中只回调预览值，松手才真正 seek（由调用方决定何时落到播放器）。
 */
@Composable
internal fun PlayerProgressBar(
    progress: Float,
    dragging: Boolean,
    onDrag: (Float) -> Unit,
    onDragFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PROGRESS_TOUCH)
            .onSizeChanged { widthPx = it.width }
            .pointerInput(widthPx) {
                var current = progress.coerceIn(0f, 1f)
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        current = seekFraction(offset.x, widthPx)
                        onDrag(current)
                    },
                    onDragEnd = { onDragFinished(current) },
                    // 取消（来电、手势被父级抢走）时不 seek，避免半路跳进度
                    onDragCancel = {},
                ) { change, _ ->
                    change.consume()
                    current = seekFraction(change.position.x, widthPx)
                    onDrag(current)
                }
            }
            // 纯点击：落在哪就 seek 到哪。拖动时位移会先被上面的手势消费，这个分支自然不会触发
            .pointerInput(widthPx) {
                detectTapGestures { offset ->
                    onDragFinished(seekFraction(offset.x, widthPx))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val fraction = progress.coerceIn(0f, 1f)
            val edge = TRACK_EDGE.toPx()
            val y = size.height / 2f
            val left = edge
            val right = size.width - edge
            val played = left + (right - left) * fraction
            val stroke = TRACK_STROKE.toPx()

            drawLine(
                color = Color.White.copy(alpha = 0.20f),
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            if (fraction > 0f) {
                drawLine(
                    color = Color.White.copy(alpha = 0.96f),
                    start = Offset(left, y),
                    end = Offset(played, y),
                    strokeWidth = stroke * 1.25f,
                    cap = StrokeCap.Round,
                )
            }
            // 圆点只在拖动时出现：平时是一道干净的细线，拖的时候给一个明确的抓取点
            if (dragging) {
                drawCircle(color = Color.White, radius = KNOB_RADIUS.toPx(), center = Offset(played, y))
            }
        }
    }
}

/** 触摸点换算成 0..1 的比例；宽度未知时给 0，越界一律夹紧。 */
internal fun seekFraction(x: Float, widthPx: Int): Float {
    if (widthPx <= 0) return 0f
    return (x / widthPx.toFloat()).coerceIn(0f, 1f)
}

/** 比例换算成毫秒，夹在 `[0, durationMs]` 内；时长为 0（未知）时不动进度。 */
internal fun seekTargetMs(fraction: Float, durationMs: Long): Long {
    if (durationMs <= 0L) return 0L
    return (fraction.coerceIn(0f, 1f) * durationMs).toLong().coerceIn(0L, durationMs)
}

/** 触摸区高度：比视觉线宽松，但不给"空白区"任何机会（Slider 当年是 43dp 且点哪跳哪）。 */
private val PROGRESS_TOUCH = 24.dp

private val TRACK_STROKE = 3.dp

/** 轨道左右各留 1dp：圆头描边画到画布边上会被裁掉一半 */
private val TRACK_EDGE = 1.dp

private val KNOB_RADIUS = 4.5.dp
