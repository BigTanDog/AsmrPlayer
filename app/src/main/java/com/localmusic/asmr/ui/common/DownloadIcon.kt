package com.localmusic.asmr.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 顶栏的下载图标（箭头入托盘）。
 *
 * 又一处"自己画"：`material-icons-core` 里没有 Download，
 * 而 `material-icons-extended` 为了几个图标要多带约 9MB（PRD「单 APK < 15MB」）。
 * 与 `TransportIcon` 同一套理由。
 */
@Composable
fun DownloadIcon(
    tint: Color,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.085f

        // 向下的箭头
        drawLine(
            color = tint,
            start = Offset(w * 0.5f, h * 0.18f),
            end = Offset(w * 0.5f, h * 0.60f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        val arrow = Path().apply {
            moveTo(w * 0.32f, h * 0.44f)
            lineTo(w * 0.5f, h * 0.62f)
            lineTo(w * 0.68f, h * 0.44f)
        }
        drawPath(arrow, tint, style = Stroke(width = stroke, cap = StrokeCap.Round))

        // 托盘
        val tray = Path().apply {
            moveTo(w * 0.22f, h * 0.72f)
            lineTo(w * 0.22f, h * 0.84f)
            lineTo(w * 0.78f, h * 0.84f)
            lineTo(w * 0.78f, h * 0.72f)
        }
        drawPath(tray, tint, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}
