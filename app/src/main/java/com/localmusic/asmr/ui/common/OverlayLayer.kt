package com.localmusic.asmr.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 叠层页根容器上再叠一个**离屏图层**（用户 2026-11-02 反馈：切换页面时下层文字会"卡住"留在屏幕上）。
 *
 * 现象：从「播放列表」点进「标签内作品流」后，上一层网格里某张卡的文字仍然显示在新页面的中间；
 * 再切到别的页面也还在。截图数像素能确认那一片是新页面背景之外的残留。
 *
 * 这是本机（LG G7 / Android 10）第三次遇到同一类问题（坑 39 详情头部、坑 40 二级页顶栏）：
 * **合成器会把某些区域当成"没变"而不重绘**。给整页一个独立的离屏缓冲后，
 * 它就是一个完整的、不透光的合成单元，下面那层怎么残留都盖得住。
 *
 * 只给"整屏叠层页"用它：每页多一个全屏缓冲，页面内的小组件别乱加。
 */
internal fun Modifier.standaloneLayer(): Modifier =
    this.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
