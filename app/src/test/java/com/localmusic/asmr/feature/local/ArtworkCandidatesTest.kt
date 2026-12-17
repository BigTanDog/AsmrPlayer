package com.localmusic.asmr.feature.local

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 回归测试：本地封面串台（R2 反馈 #1）。
 *
 * 之前固定取面包屑第 1 层，ASMR 目录里那张图被整个 ASMR 复用，换作品封面不变。
 * 规则是「从最后一层往里找，最多回退两层，不碰第 0 层（SAF 根）」。
 */
class ArtworkCandidatesTest {

    @Test
    fun `作品层在前_最多回退两层`() {
        // 根 / ASMR / 作品 -> 先查作品，再查 ASMR
        assertEquals(listOf(2, 1), artworkCandidates(3))
    }

    @Test
    fun `多一层时先查内层`() {
        // 根 / ASMR / 作品 / 特典 -> 特典, 作品, ASMR
        assertEquals(listOf(3, 2, 1), artworkCandidates(4))
    }

    @Test
    fun `再深也只回退两层`() {
        assertEquals(listOf(5, 4, 3), artworkCandidates(6))
    }

    @Test
    fun `只有根或根加一级时不查封面`() {
        assertEquals(emptyList<Int>(), artworkCandidates(1))
        assertEquals(emptyList<Int>(), artworkCandidates(0))
    }
}
