package com.localmusic.asmr.feature.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R18 回归：播放页收起卡死（用户 2026-11-21 反馈，可稳定复现：收起动画期间点一下页面）。
 *
 * 根因见 `decisions/044` / HANDOVER 坑 52：收尾原来写在 `animateTo` 之后，
 * 动画被 `snapTo` 抢占时抛 `CancellationException`，收尾永不执行 → 叠层永久留在屏上。
 * 这里通过注入动画执行器确定性地复现两条路径，不依赖真机。
 */
class PlayerExpandStateTest {

    /** 收起动画被打断（snapTo / 另一段动画抢占）时，收尾也必须执行 */
    @Test
    fun collapseCleanupRunsWhenAnimationIsInterrupted() = runTest {
        val state = PlayerExpandState(
            expanded = true,
            startPage = 1,
            animateProgress = { _, _, _ -> throw CancellationException("被 snapTo 抢占") },
        )

        state.close(this)
        advanceUntilIdle()

        assertFalse("收起意图要立刻生效", state.showPlayer)
        assertFalse("修复前这里是 true：叠层留在屏上，吃掉所有点击", state.overlayVisible)
        assertEquals("起点页要清回封面页", 0, state.startPage)
        assertFalse("closing 必须复位，否则第二次收起会被去重挡掉", state.closing)
    }

    /** 收起途中又被打开（点迷你条）：收尾不许把叠层摘掉 */
    @Test
    fun reopeningDuringCollapseKeepsOverlay() = runTest {
        val state = PlayerExpandState(
            expanded = true,
            animateProgress = { target, _, _ ->
                // 收起（0f）一直挂着，模拟"随时会被下一段动画抢占"；展开（1f）立即完成
                if (target == 0f) awaitCancellation()
            },
        )
        val job = Job()
        val scope = CoroutineScope(coroutineContext + job)
        state.close(scope)
        runCurrent()
        assertTrue("收起动画应已开始", state.closing)

        state.open(2, scope)
        runCurrent()
        job.cancel()
        advanceUntilIdle()

        assertTrue(state.showPlayer)
        assertTrue("重新打开后叠层必须还在，不能在半空中消失", state.overlayVisible)
        assertEquals(2, state.startPage)
        assertFalse(state.closing)
    }

    /** 连点收起不起第二条动画，避免两条协程互相抢 progress */
    @Test
    fun secondCloseWhileAnimatingIsIgnored() = runTest {
        var collapseAnimations = 0
        val state = PlayerExpandState(
            expanded = true,
            animateProgress = { target, _, _ ->
                if (target == 0f) {
                    collapseAnimations++
                    awaitCancellation()
                }
            },
        )
        val job = Job()
        val scope = CoroutineScope(coroutineContext + job)

        state.close(scope)
        runCurrent()
        state.close(scope)
        runCurrent()

        assertEquals("第二次收起必须被去重", 1, collapseAnimations)
        job.cancel()
        advanceUntilIdle()
    }

    /** 收起动画期间手势让路（否则再摸一下就把收尾打断） */
    @Test
    fun gesturesAreDisabledWhileCollapsing() = runTest {
        val state = PlayerExpandState(
            expanded = true,
            animateProgress = { target, _, _ -> if (target == 0f) awaitCancellation() },
        )
        assertTrue("展开态可以下滑收起", state.canDrag())

        val job = Job()
        state.close(CoroutineScope(coroutineContext + job))
        runCurrent()
        assertFalse("收起途中不接手势", state.canDrag())

        job.cancel()
        advanceUntilIdle()
    }
}
