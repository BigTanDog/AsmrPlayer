package com.localmusic.asmr.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import com.localmusic.asmr.ui.common.PlayerExpandAnchors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 播放页联动状态（R17）：`showPlayer`（开着没有）+ 展开进度 + 三个几何锚点。
 *
 * 从 `ShellScreen` 拆出来是为了让首页骨架只留"装配"——状态机、动画时长和转屏口径都在这里，
 * 改观感/查联动只翻这一个文件（TDD §11.17）。
 *
 * 转屏口径（坑 22）：只落盘 `showPlayer` / `startPage`，`progress` 重建时直接是 1 ——
 * 恢复出来的播放页**不重放展开动画**；收起动画进行中转屏则恢复成"关着"。
 *
 * R18（坑 52 / `decisions/044`）修了「收起卡住」：收尾必须在 `finally` 里无条件执行。
 * 旧写法把 `overlayVisible = false` 放在 `animateTo` 之后，收起的 550ms 内用户再点一下页面，
 * 手势里的 `snapTo` 会抢占并打断动画 → 收尾永不执行 → 叠层永久留在屏上吃掉所有点击。
 */
@Stable
class PlayerExpandState(
    expanded: Boolean = false,
    startPage: Int = 0,
    /**
     * 动画执行器（默认走 [Animatable.animateTo]）。留出注入口只为单测能确定性地模拟
     * 「收起动画被抢占/被取消」这条路径，运行期永远用默认实现。
     */
    private val animateProgress: (suspend (target: Float, durationMs: Int, easing: Easing) -> Unit)? = null,
) {
    var showPlayer by mutableStateOf(expanded)
        private set

    var startPage by mutableStateOf(startPage)
        private set

    /** 过渡期间是否还留在组合里：收起动画跑完才摘掉 */
    var overlayVisible by mutableStateOf(expanded)
        private set

    /** 收起动画是否在跑：手势据此让路（收起中再摸一下会把收尾打断，坑 52） */
    var closing by mutableStateOf(false)
        private set

    val progress = Animatable(if (expanded) 1f else 0f)
    val anchors = PlayerExpandAnchors()

    /** 给子节点的 provider 用：只读 progress，不追加 lambda 分配 */
    val progressValue: () -> Float = { progress.value }

    /** 手势可用性：只有"展开且没在收起"才允许下滑（收起途中不再接手势） */
    val canDrag: () -> Boolean = { showPlayer && !closing }

    /** 展开入口（三个迷你条宿主 / 字幕行起播都走这里）；page=1 表示直接落在歌词页（FR-D6a） */
    fun open(page: Int, scope: CoroutineScope) {
        startPage = page
        showPlayer = true
        overlayVisible = true
        // 收起途中又被打开：让展开动画接管，收起协程被抢占后的收尾由 showPlayer 守卫跳过
        closing = false
        if (progress.value < 1f) {
            scope.launch {
                animateTo(1f, PlayerExpandMath.EXPAND_ANIM_MS, PlayerExpandMath.SETTLE_EASING)
            }
        }
    }

    /** 收起入口（返回键 / 下行箭头 / 下滑过阈值 / 快滑都走这里） */
    fun close(scope: CoroutineScope) {
        // 已经在收起（动画进行中）：不再起第二条去抢 progress
        if (closing) return
        closing = true
        showPlayer = false
        scope.launch {
            try {
                animateTo(0f, PlayerExpandMath.COLLAPSE_ANIM_MS, PlayerExpandMath.COLLAPSE_EASING)
            } finally {
                // 正常跑完、被 snapTo/open 抢占、协程被取消 —— 三种情况都必须走到这里
                finishCollapse()
            }
        }
    }

    /**
     * 收起收尾（幂等）：
     * - 仍然"关着"→ 清起点页、摘叠层；
     * - 期间又被 [open] 打开 → 只清 `closing`，叠层保住（否则页面会在半空中消失）。
     */
    internal fun finishCollapse() {
        if (!showPlayer) {
            startPage = 0
            overlayVisible = false
        }
        closing = false
    }

    private suspend fun animateTo(target: Float, durationMs: Int, easing: Easing) {
        val injected = animateProgress
        if (injected != null) {
            injected(target, durationMs, easing)
        } else {
            progress.animateTo(target, tween(durationMs, easing = easing))
        }
    }

    companion object {
        val Saver: Saver<PlayerExpandState, List<Any>> = Saver(
            save = { listOf(it.showPlayer, it.startPage) },
            restore = { PlayerExpandState(it[0] as Boolean, it[1] as Int) },
        )
    }
}
