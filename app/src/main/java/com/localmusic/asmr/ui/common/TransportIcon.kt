package com.localmusic.asmr.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 播放控件的图标。
 *
 * 自己画而不是用 `material-icons-extended`：那个包为了几个图标要多带 ~9MB，
 * 与 PRD「单 APK < 15MB」直接冲突。core 图标集里也没有 Pause / SkipNext / Repeat。
 */
@Composable
fun TransportIcon(
    kind: TransportKind,
    tint: Color,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        when (kind) {
            TransportKind.Play -> {
                val path = Path().apply {
                    moveTo(w * 0.30f, h * 0.20f)
                    lineTo(w * 0.80f, h * 0.50f)
                    lineTo(w * 0.30f, h * 0.80f)
                    close()
                }
                drawPath(path, tint)
            }

            TransportKind.Pause -> {
                val barW = w * 0.16f
                drawRoundRect(
                    color = tint,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.30f, h * 0.22f),
                    size = androidx.compose.ui.geometry.Size(barW, h * 0.56f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 3f),
                )
                drawRoundRect(
                    color = tint,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.54f, h * 0.22f),
                    size = androidx.compose.ui.geometry.Size(barW, h * 0.56f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 3f),
                )
            }

            TransportKind.Prev, TransportKind.Next -> {
                // 基准画的是「下一首」：三角形指向右，竖条在右侧。
                // 上一首整体做水平镜像 —— 之前把镜像加在 Next 上，两个图标正好反了。
                val mirror = kind == TransportKind.Prev
                fun mx(x: Float) = if (mirror) w - x else x

                val path = Path().apply {
                    moveTo(mx(w * 0.30f), h * 0.22f)
                    lineTo(mx(w * 0.30f), h * 0.78f)
                    lineTo(mx(w * 0.66f), h * 0.50f)
                    close()
                }
                drawPath(path, tint)
                drawRect(
                    color = tint,
                    topLeft = androidx.compose.ui.geometry.Offset(mx(w * 0.74f) - w * 0.04f, h * 0.22f),
                    size = androidx.compose.ui.geometry.Size(w * 0.08f, h * 0.56f),
                )
            }
        }
    }
}

enum class TransportKind { Play, Pause, Prev, Next }
