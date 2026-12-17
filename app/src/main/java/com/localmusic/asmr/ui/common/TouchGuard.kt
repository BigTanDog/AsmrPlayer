package com.localmusic.asmr.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 整屏叠层的「事件兜底」：把落在空白区的**按下**吃掉，不让它漏给底下那一层。
 *
 * 播放页 / 详情页 / 设置页都是外层 `Box` 里叠在列表上的**兄弟节点**。Compose 的
 * 命中测试只看节点上有没有 `Modifier.pointerInput`，**不看画了什么**——所以这些
 * 页面里没有手势的区域（封面与进度条之间的空档、歌词页整片、详情页卡片之间的缝）
 * 会把点击原样交给下面的列表行，表现成「随手一点就跳到别的作品 / 进度条瞬间归零」
 * （用户反馈 #3，歌词页整片没手势，所以必现）。
 *
 * 只吃 `down`，不吃后续的 move/up：本页内的子节点在命中顺序里排在父节点之前，
 * 该点的点击与拖拽早就处理完了；而底下那一层的行再也等不到 `down`，点击不成立。
 * 反过来，如果连 move 一起吃掉，正在拖拽的子节点（pager、LazyColumn、滑块）会收到
 * 「被别的节点消费了」的信号而中断——所以这里只留一个 down。
 */
internal fun Modifier.blockTouchesBelow(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false).consume()
    }
}
