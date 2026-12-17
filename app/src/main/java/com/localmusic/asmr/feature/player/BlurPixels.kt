package com.localmusic.asmr.feature.player

/**
 * 纯 Kotlin 的方框模糊（box blur），操作 ARGB_8888 的 int 像素。
 *
 * 为什么不直接用 `Modifier.blur`：它要 Android 12（API 31）才有 RenderEffect，
 * LG G7 这类 Android 10 机型上什么都不会发生，只能靠黑遮罩压暗——
 * 而用户要的是"磨砂玻璃"，不是"看不清"。所以在 CPU 上自己做：
 * 先在很小的图上糊（几万像素，几毫秒），再交给 Compose 放大铺满，
 * 放大本身也是双线性插值，等于又糊了一道，观感正好。
 *
 * 抽成不碰 Android 类的纯函数是为了能单测：模糊对不对不需要真机。
 */
internal object BlurPixels {

    /**
     * 就地跑 [passes] 轮「横向 + 纵向」方框模糊。
     *
     * @param radius 半径（像素）：越大越糊；1 = 只和左右上下各一个像素平均
     * @param passes 轮数：多跑几轮逼近高斯，1 轮会留下方框状的光斑
     */
    fun blur(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int) {
        if (width <= 0 || height <= 0) return
        if (radius <= 0 || passes <= 0) return
        val temp = IntArray(pixels.size)
        repeat(passes) {
            pass(pixels, temp, width, height, radius, horizontal = true)
            pass(temp, pixels, width, height, radius, horizontal = false)
        }
    }

    /**
     * 单方向（横或纵）的一遍：滑动窗口累加，复杂度 O(像素数)，与半径无关。
     *
     * 越界的取样位置夹到边缘（clamp），这样画面边缘不会因为窗口里混进透明像素而发暗。
     */
    private fun pass(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int, horizontal: Boolean) {
        val len = if (horizontal) width else height
        val lines = if (horizontal) height else width
        val window = radius * 2 + 1

        fun indexAt(line: Int, pos: Int): Int {
            val clamped = pos.coerceIn(0, len - 1)
            return if (horizontal) line * width + clamped else clamped * width + line
        }

        for (line in 0 until lines) {
            var sumA = 0
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (i in -radius..radius) {
                val c = src[indexAt(line, i)]
                sumA += (c ushr 24) and 0xFF
                sumR += (c shr 16) and 0xFF
                sumG += (c shr 8) and 0xFF
                sumB += c and 0xFF
            }
            for (i in 0 until len) {
                val index = indexAt(line, i)
                dst[index] = ((sumA / window) shl 24) or
                    ((sumR / window) shl 16) or
                    ((sumG / window) shl 8) or
                    (sumB / window)

                val out = src[indexAt(line, i - radius)]
                sumA -= (out ushr 24) and 0xFF
                sumR -= (out shr 16) and 0xFF
                sumG -= (out shr 8) and 0xFF
                sumB -= out and 0xFF

                val inc = src[indexAt(line, i + radius + 1)]
                sumA += (inc ushr 24) and 0xFF
                sumR += (inc shr 16) and 0xFF
                sumG += (inc shr 8) and 0xFF
                sumB += inc and 0xFF
            }
        }
    }
}
