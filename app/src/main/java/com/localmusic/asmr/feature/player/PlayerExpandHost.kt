package com.localmusic.asmr.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.localmusic.asmr.ui.common.PlayerExpandAnchors
import com.localmusic.asmr.ui.common.blockTouchesBelow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 播放页叠层（R17）：一个 `progress`（0 = 迷你条，1 = 全屏）驱动整段过渡。
 *
 * 三层，自下而上：
 * 1. **背景**：`PlayerBackdrop` 按 `lerp(迷你条矩形, 全屏矩形, f)` 裁剪揭示——从条的位置上下铺开；
 *    顶部圆角在面板接近屏幕顶端时把缺口用同一份背景补齐（贴边不露馅）。
 * 2. **播放页内容**：`content` 槽位（`PlayerScreen`），用同一路径裁剪，保证标题/控件不会画到揭示矩形外。
 * 3. **飞行封面**：布局尺寸/位置在迷你条封面矩形与封面页矩形之间 lerp，圆角 10dp↔6dp；
 *    用布局插值而非 `graphicsLayer` 非等比缩放，避免把图拉变形（单节点，成本可忽略）。
 *
 * `progress` 只在 layout / draw / graphicsLayer 阶段读取（provider 模式），不触发逐帧重组。
 * 缺口补底与飞行封面都不碰 `measure` 之外的重活；背景图有 Coil 缓存，不重复解码。
 *
 * 叠层空白处只吃 `down`（[blockTouchesBelow]，`decisions/014`），避免点击漏给底下的列表行。
 */
@Composable
fun PlayerExpandHost(
    progress: Animatable<Float, AnimationVector1D>,
    anchors: PlayerExpandAnchors,
    artworkUri: String?,
    onCollapse: () -> Unit,
    /** 手势闸门：只有"展开且没在收起"才接下滑（收起途中接到手势会打断收尾，坑 52） */
    expanded: () -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (coverDrag: Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val velocity = remember { VelocityTracker() }
    val thresholdPx = with(LocalDensity.current) { PlayerExpandMath.DISMISS_THRESHOLD_DP.dp.toPx() }

    // 下滑收起只挂在封面页上（由调用方把 coverDrag 传给 CoverPage），纵向手势归这一页
    val coverDrag = Modifier.pointerInput(anchors) {
        detectVerticalDragGestures(
            onDragStart = { velocity.resetTracking() },
            onVerticalDrag = { change, dy ->
                // 收起动画进行中一律不接：任何 snapTo 都会抢占并打断收起动画（坑 52 / decisions/044）
                if (!expanded()) return@detectVerticalDragGestures
                velocity.addPointerInputChange(change)
                // 只认向下；已在半路时允许向上拖回
                if (dy > 0f || progress.value < 1f) {
                    change.consume()
                    scope.launch {
                        progress.snapTo((progress.value - dy / anchors.coverTravelPx).coerceIn(0f, 1f))
                    }
                }
            },
            onDragEnd = {
                if (!expanded()) {
                    velocity.resetTracking()
                    return@detectVerticalDragGestures
                }
                val v = velocity.calculateVelocity().y
                velocity.resetTracking()
                when (PlayerExpandMath.decideRelease(progress.value, v, anchors.coverTravelPx, thresholdPx)) {
                    // 收起交给外层（同一个收起动画），过阈值/快滑都走它
                    PlayerExpandMath.Release.COLLAPSE -> onCollapse()
                    PlayerExpandMath.Release.EXPAND -> scope.launch {
                        progress.animateTo(
                            1f,
                            tween(PlayerExpandMath.EXPAND_ANIM_MS, easing = PlayerExpandMath.SETTLE_EASING),
                        )
                    }
                }
            },
            onDragCancel = {
                // 收起途中被取消也弹回全屏会和收起动画打架，闸门关着就什么都不做
                if (!expanded()) return@detectVerticalDragGestures
                scope.launch {
                    progress.animateTo(
                        1f,
                        tween(PlayerExpandMath.EXPAND_ANIM_MS, easing = PlayerExpandMath.SETTLE_EASING),
                    )
                }
            },
        )
    }

    BoxWithConstraints(modifier.fillMaxSize().blockTouchesBelow()) {
        val screen = Rect(0f, 0f, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val density = LocalDensity.current
        val cornerFillPaint = remember { Paint() }

        // 揭示矩形与顶部圆角：两个图层共用同一份几何，保证内容不会被画到背景之外
        fun sheetGeometry(): Pair<Rect, Float> {
            val bar = anchors.miniBar ?: screen
            val clip = PlayerExpandMath.lerpRect(bar, screen, progress.value)
            val r = with(density) { PlayerExpandMath.sheetTopCornerDp(progress.value).dp.toPx() }
            return clip to r
        }

        // ① 背景层
        Box(
            Modifier
                .fillMaxSize()
                .drawWithContent {
                    val (clip, r) = sheetGeometry()
                    val fill = PlayerExpandMath.topCornerFillAlpha(progress.value)
                    if (fill > 0f && r > 0f) {
                        // 只补圆角所在的那条顶部带；与面板重叠的部分随后被不透明面板盖住，
                        // 真正露出来的只有缺口，不会在面板上方多出一条色带。
                        val band = Rect(clip.left, clip.top, clip.right, clip.top + r)
                        cornerFillPaint.alpha = fill
                        drawContext.canvas.saveLayer(band, cornerFillPaint)
                        clipRect(band.left, band.top, band.right, band.bottom) {
                            this@drawWithContent.drawContent()
                        }
                        drawContext.canvas.restore()
                    }
                    clipPath(sheetClipPath(clip, r)) {
                        this@drawWithContent.drawContent()
                    }
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = PlayerExpandMath.backdropAlpha(progress.value) },
            ) {
                // 背景是封面糊成的磨砂玻璃（PRD §5.3），展开时从条的位置上下铺开
                PlayerBackdrop(artworkUri)
            }
        }

        // ② 播放页内容层（与背景同一路径裁剪）
        Box(
            Modifier
                .fillMaxSize()
                .drawWithContent {
                    val (clip, r) = sheetGeometry()
                    clipPath(sheetClipPath(clip, r)) {
                        this@drawWithContent.drawContent()
                    }
                },
        ) {
            content(coverDrag)
        }

        // ③ 飞行封面（最上层；其矩形恒在揭示矩形内，无需再裁）
        FlyingCover(artworkUri, anchors, screen.width, progress)
    }
}

/** 面板形状：顶部两个圆角、底部直角（底边永远贴屏幕底缘） */
private fun sheetClipPath(clip: Rect, r: Float): Path = Path().apply {
    addRoundRect(
        RoundRect(
            rect = clip,
            topLeft = CornerRadius(r, r),
            topRight = CornerRadius(r, r),
            bottomRight = CornerRadius.Zero,
            bottomLeft = CornerRadius.Zero,
        ),
    )
}

/**
 * 飞行封面：从迷你条那张飞到封面页那张。
 *
 * 解码尺寸**必须显式固定**（`ImageRequest.size`）：`AsyncImage` 默认按父约束解析尺寸，
 * 而这里每帧都在改尺寸，不固定就会逐帧重新解码（首版在测试 app 里用的是 Canvas 才没暴露）。
 *
 * 封面页那张在 f=1 时接回来（[PlayerExpandMath.coverPageAlpha]），两张同矩形同图，切换不可见。
 * 从歌词页起播时 page 0 在屏幕外，此层整体不画（[PlayerExpandMath.coverRectOnScreen]）。
 */
@Composable
private fun FlyingCover(
    artworkUri: String?,
    anchors: PlayerExpandAnchors,
    screenWidth: Float,
    progress: Animatable<Float, AnimationVector1D>,
) {
    val mini = anchors.miniCover
    val full = anchors.fullCover
    if (artworkUri == null || mini == null || full == null) return
    if (!PlayerExpandMath.coverRectOnScreen(full, screenWidth)) return

    val context = LocalContext.current
    val request = remember(artworkUri, screenWidth) {
        ImageRequest.Builder(context)
            .data(artworkUri)
            .size(screenWidth.roundToInt())
            .crossfade(false)
            .build()
    }

    Box(
        Modifier.fillMaxSize().layout { measurable, constraints ->
            val r = PlayerExpandMath.lerpRect(mini, full, progress.value)
            val w = r.width.roundToInt().coerceAtLeast(1)
            val h = r.height.roundToInt().coerceAtLeast(1)
            val placeable = measurable.measure(Constraints.fixed(w, h))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.placeRelative(r.left.roundToInt(), r.top.roundToInt())
            }
        },
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                alpha = PlayerExpandMath.flyingCoverAlpha(progress.value)
                clip = true
                shape = RoundedCornerShape(PlayerExpandMath.COVER_CORNER_DP.dp.toPx())
            },
        )
    }
}
