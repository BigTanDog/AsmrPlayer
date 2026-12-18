package com.localmusic.asmr.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 固定深色，不跟随系统、不提供切换（PRD §4.7 / §5.3，浅色方案没有设计）。
 *
 * 2026-11-02 按 `AsmrPlayer-UI/redesign-v4.html` 整板重取（用户重新设计了一版图案与配色）。
 * **取值与设计稿的 CSS 变量一一对应**，改色请两边一起改：
 *
 * | 设计稿变量 | 值 | 这里对应的槽位 |
 * |---|---|---|
 * | `--l0` 页面底 | `#121110` | `background` / `surface` |
 * | `--l1` 卡片层 | `#1D1A17` | `surfaceContainer` |
 * | `--l2` 悬浮层（迷你条 / 图标块） | `#292420` | `surfaceContainerHigh` |
 * | `--l3` 选中层 | `#332D27` | `surfaceContainerHighest` |
 * | `--t1` 主文字 | `#F4EFE8` | `onBackground` / `onSurface` |
 * | `--t2` 次文字 | `#B0A599` | `onSurfaceVariant` |
 * | `--ac` 强调 | `#6E9AD1` | `primary` |
 * | `--hair-2` 描边 | 暖白 11% | `outline`（`#2A2521` 近似） |
 *
 * 两个**语义**也要跟着搬（只改色值不够）：
 * 1. 设计稿里"选中"是 `--l3` 底 + `--t1` 字，**不是蓝底**（`.tg button.on {}`），
 *    所以 chip 与顶部双段控件的选中态不能用 `primary` 铺底；
 * 2. 迷你条是 `--l2` 那层，进度线才是 `--ac`。
 */
private val DarkColors = darkColorScheme(
    // --ac：只用于文字/线条/进度这类"强调"，不再大面积铺底
    primary = Color(0xFF6E9AD1),
    onPrimary = Color(0xFFFFFFFF),
    background = Color(0xFF121110),
    onBackground = Color(0xFFF4EFE8),
    surface = Color(0xFF121110),
    onSurface = Color(0xFFF4EFE8),
    // --l1 卡片层：列表行、作品卡、播放列表卡
    surfaceContainer = Color(0xFF1D1A17),
    // --l2 悬浮层：迷你条、封面占位块
    surfaceContainerHigh = Color(0xFF292420),
    // --l3 选中层：选中的 chip / 分段控件
    surfaceContainerHighest = Color(0xFF332D27),
    onSurfaceVariant = Color(0xFFB0A599),
    // --hair-2（暖白 11% 叠在 #121110 上的近似值）
    outline = Color(0xFF2A2521),
)

/** 设计稿第三级字色（`.t3`）：说明文字、行尾 value 统一用它 */
internal val TEXT_3 = Color(0xFF948A80)

/** 设计稿第四级字色（`.t4`）：更弱的辅助说明 */
internal val TEXT_4 = Color(0xFF6E655D)

/** 设计稿 `--gold`：评分、收藏与「当前读取目录」的金点共用 */
internal val GOLD = Color(0xFFC6A275)

/** R24：详情页爱心「已收藏」的暖红（草稿第 8 屏 #C97D7D）；未收藏用 `onSurfaceVariant` 灰 */
internal val FAVORITE_ON = Color(0xFFC97D7D)

@Composable
fun AsmrTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content,
    )
}
