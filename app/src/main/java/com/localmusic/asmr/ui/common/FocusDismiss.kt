package com.localmusic.asmr.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager

/**
 * 落点是否该清焦点（都换算成窗口坐标）。抽成纯函数是为了能单测：
 * 判定写反会变成"点输入框内部也失焦"，比原来的 bug 更难用。
 */
internal fun shouldClearFocus(fieldBounds: Rect, tapPoint: Offset): Boolean =
    !fieldBounds.contains(tapPoint)

/**
 * 点击输入框以外的任何地方 → 交还焦点并收起键盘（R18）。
 *
 * 为什么不用 `detectTapGestures` 挂在页面根上：`clickable`/`Button`/`FilterChip` 这些控件
 * 会自己把 `down` 吃掉，父节点的手势收不到事件——点 chips、点卡片时焦点仍不会取消。
 * 这里用 `PointerEventPass.Initial`（父→子的第一趟）**只观察、不消费**，
 * 所以任何区域（含被控件占满的区域）都能触发；同时不影响控件本身的点击。
 *
 * 用法：
 * ```
 * var field by remember { mutableStateOf<LayoutCoordinates?>(null) }
 * Column(Modifier.clearFocusOnTapOutside { field }) {
 *     OutlinedTextField(..., modifier = Modifier.onGloballyPositioned { field = it })
 * }
 * ```
 *
 * @param fieldBounds 输入框的布局坐标；为 null（还没布局/已离开组合）时不做任何事。
 */
@Composable
fun Modifier.clearFocusOnTapOutside(fieldBounds: () -> LayoutCoordinates?): Modifier {
    val focusManager = LocalFocusManager.current
    // 调用方每次重组都会给新 lambda，用 rememberUpdatedState 包住，避免 pointerInput 拿到旧闭包
    val bounds = rememberUpdatedState(fieldBounds)
    var self by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return this
        // 自己的坐标：落点是本节点的局部坐标，要先换算到窗口坐标才能和输入框比较
        .onGloballyPositioned { self = it }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val field = bounds.value() ?: return@awaitEachGesture
                val anchor = self ?: return@awaitEachGesture
                if (shouldClearFocus(field.boundsInWindow(), anchor.localToWindow(down.position))) {
                    focusManager.clearFocus()
                }
            }
        }
}
