package com.localmusic.asmr.ui.common

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.localmusic.asmr.feature.player.PlayerExpandMath

/**
 * 播放条 ↔ 播放页联动的几何锚点（R17）。
 *
 * 迷你条与封面页在布局完成后上报自己的矩形（`boundsInRoot`），播放页叠层按这三个矩形
 * 插值出揭示裁剪与飞行封面——单一出处是**实际布局**，不硬编码任何坐标。
 *
 * 多个迷你条宿主同时在场时（首页 / 收藏 / 播放列表 / 标签流 / 详情页），
 * 按组合顺序**最后上报者生效**：ShellScreen 根 Box 里后组合的页面盖在上面，与 z 序一致。
 * 宿主顺序若调整，这里的行为随之变化（`decisions/043`）。
 */
@Stable
class PlayerExpandAnchors {
    var miniBar by mutableStateOf<Rect?>(null)
    var miniCover by mutableStateOf<Rect?>(null)
    var fullCover by mutableStateOf<Rect?>(null)

    /** 封面行程（px）：跟手拖动时 dy → progress 的换算分母 */
    val coverTravelPx: Float
        get() = PlayerExpandMath.coverTravelPx(miniCover?.top ?: 0f, fullCover?.top ?: 0f)
}
