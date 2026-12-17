package com.localmusic.asmr.feature.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 播放页背景：**封面糊成磨砂玻璃**（R4 反馈 #2，替换 R3 的「90% 黑遮罩」）。
 *
 * R3 是「原尺寸封面 + 一层几乎全黑的遮罩」，用户的原话是「看不清轮廓」满足了，
 * 但整体是黑的，跟他给的参考图（网易云/salt.music 那种磨砂玻璃）完全不是一回事。
 * 现在改成：
 * 1. 把封面**在 CPU 上真糊一遍**（[BlurPixels]，先缩到 [BackdropStyle.DECODE_WIDTH]
 *    宽再糊，最后交给 Compose 放大铺满）——低版本安卓没有 RenderEffect，
 *    只有这样 LG G7（Android 10）上才真的能糊；
 * 2. 去掉黑遮罩，改一层极淡的白（[BackdropStyle.FROST_ALPHA]）当"玻璃"，
 *    画面还是封面的颜色，但雾蒙蒙看不出内容；
 * 3. 只在压着白色文字的两端各加一点暗（顶部标题、底部三键），保证可读性。
 *
 * **想调力度只改 [BackdropStyle]**，那里每个常量都有说明。
 */
@Composable
fun PlayerBackdrop(artworkUri: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val frosted by produceState<ImageBitmap?>(initialValue = null, artworkUri) {
        value = artworkUri?.takeIf { it.isNotBlank() }?.let { loadFrosted(context, it) }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        frosted?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 「玻璃」这一层：极淡的白，把画面提成雾面。数值越大越白越亮
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.White.copy(alpha = BackdropStyle.FROST_ALPHA))
        )

        // 只压文字所在的两端。中间几乎不加暗，磨砂的颜色才透得出来
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = BackdropStyle.SCRIM_TOP),
                        0.45f to Color.Black.copy(alpha = BackdropStyle.SCRIM_MIDDLE),
                        1f to Color.Black.copy(alpha = BackdropStyle.SCRIM_BOTTOM),
                    )
                )
        )
    }
}

/**
 * 取一张小图、糊掉、转成 [ImageBitmap]。
 *
 * 结果进 [FrostCache]：播放页来回开关很频繁，同一首没必要每次重算。
 * 失败（没有封面、解码失败）返回 null，界面就只剩渐变底，不崩也不白屏。
 */
private suspend fun loadFrosted(context: Context, data: String): ImageBitmap? {
    FrostCache.get(data)?.let { return it }
    return withContext(Dispatchers.IO) {
        val request = ImageRequest.Builder(context)
            .data(data)
            // 只按宽度解码：糊完之后细节全没了，解到屏幕尺寸纯属浪费内存
            .size(BackdropStyle.DECODE_WIDTH)
            .allowHardware(false)
            .build()
        val drawable = runCatching { context.imageLoader.execute(request) }
            .getOrNull()
            ?.let { it as? SuccessResult }
            ?.drawable
            ?: return@withContext null
        val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: drawable.toBitmap()
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, true) ?: return@withContext null
        val pixels = IntArray(copy.width * copy.height)
        copy.getPixels(pixels, 0, copy.width, 0, 0, copy.width, copy.height)
        BlurPixels.blur(pixels, copy.width, copy.height, BackdropStyle.BLUR_RADIUS_PX, BackdropStyle.BLUR_PASSES)
        copy.setPixels(pixels, 0, copy.width, 0, 0, copy.width, copy.height)
        val image = copy.asImageBitmap()
        FrostCache.put(data, image)
        image
    }
}

/** 糊好的背景只留最近三张：播放页最多就在当前曲前后翻来翻去 */
private object FrostCache {
    private val cache = LruCache<String, ImageBitmap>(3)

    fun get(key: String): ImageBitmap? = cache.get(key)

    fun put(key: String, value: ImageBitmap) = cache.put(key, value)
}

/**
 * 背景可调参数（用户要求「告诉我应该在哪里调整」）。
 *
 * - [DECODE_WIDTH] 参与模糊的图有多宽：**调大更接近原图色块、调小更快更糊**；
 * - [BLUR_RADIUS_PX] 模糊半径（按 [DECODE_WIDTH] 那个小图的像素算）：
 *   **数值越大越糊**，40 以上基本只剩色块；
 * - [BLUR_PASSES] 模糊轮数：3 轮接近高斯，只跑 1 轮会看到方框状光斑；
 * - [FROST_ALPHA] 玻璃的白度：0.10 微雾，0.20 明显发白，**越大越亮**；
 * - [SCRIM_TOP]/[SCRIM_MIDDLE]/[SCRIM_BOTTOM] 三处压暗：只影响白色文字的对比度，
 *   想要"几乎全亮"就把三个都调到 0.10 以下。
 *
 * 别再用「把图缩到 24px 再放大」来省事：那是 R2/R3 那版马赛克的来源。
 */
internal object BackdropStyle {
    /** 参与模糊的解码宽度（像素） */
    const val DECODE_WIDTH = 180

    /** 模糊半径（小图像素） */
    const val BLUR_RADIUS_PX = 12

    /** 模糊轮数 */
    const val BLUR_PASSES = 3

    /** 磨砂玻璃的白度 */
    const val FROST_ALPHA = 0.12f

    /** 顶部压暗（标题区） */
    const val SCRIM_TOP = 0.28f

    /** 中部压暗（几乎不加） */
    const val SCRIM_MIDDLE = 0.10f

    /** 底部压暗（进度条与三键） */
    const val SCRIM_BOTTOM = 0.46f
}
