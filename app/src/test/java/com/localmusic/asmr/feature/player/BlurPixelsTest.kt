package com.localmusic.asmr.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 磨砂背景的模糊算子（R4 反馈 #2）。
 *
 * 只测纯函数：真机上看的是「有没有糊开、会不会发黑」，
 * 而这两点在 24 行以内的实现里由「权重是否归一」「边界是否夹紧」决定，
 * 都能在小图上算清楚，不需要截图比对。
 */
class BlurPixelsTest {

    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun red(c: Int) = (c shr 16) and 0xFF

    @Test
    fun uniformImageStaysUnchanged() {
        // 同一张纯色图糊完必须还是同一个颜色：权重没归一（比如少除一个 window）
        // 会整体偏暗，观感就是"背景被压黑了"，正是用户吐槽的那件事
        val width = 8
        val height = 5
        val pixels = IntArray(width * height) { argb(0xFF, 0x40, 0x80, 0xC0) }

        BlurPixels.blur(pixels, width, height, radius = 3, passes = 3)

        pixels.forEach { assertEquals(0x40, red(it)) }
        pixels.forEach { assertEquals(0xC0, (it and 0xFF)) }
    }

    @Test
    fun sharpEdgeTurnsIntoGradient() {
        // 左黑右白的硬边：糊完边界附近必须是灰，不再是 0 或 255
        val width = 16
        val height = 3
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            if (x < width / 2) argb(0xFF, 0, 0, 0) else argb(0xFF, 0xFF, 0xFF, 0xFF)
        }

        BlurPixels.blur(pixels, width, height, radius = 2, passes = 2)

        val centerRow = height / 2 * width
        val nearEdge = red(pixels[centerRow + width / 2 - 1])
        assertNotEquals(0, nearEdge)
        assertNotEquals(0xFF, nearEdge)
        assertTrue("边界附近应是中间灰度，实际 $nearEdge", nearEdge in 1..0xFE)
    }

    @Test
    fun zeroRadiusOrPassesLeavesImageUntouched() {
        // 参数退化（比如屏宽算出 0）时不能把背景弄花，也不能抛
        val pixels = intArrayOf(argb(0xFF, 1, 2, 3), argb(0xFF, 4, 5, 6))
        val copy = pixels.copyOf()

        BlurPixels.blur(pixels, width = 2, height = 1, radius = 0, passes = 3)
        BlurPixels.blur(pixels, width = 2, height = 1, radius = 2, passes = 0)
        BlurPixels.blur(pixels, width = 0, height = 0, radius = 3, passes = 1)

        assertArrayEquals(copy, pixels)
    }

    private fun assertArrayEquals(expected: IntArray, actual: IntArray) {
        assertEquals(expected.size, actual.size)
        expected.indices.forEach { assertEquals(expected[it], actual[it]) }
    }
}
