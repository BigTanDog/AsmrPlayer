package com.localmusic.asmr

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.localmusic.asmr.ui.ShellScreen
import com.localmusic.asmr.ui.theme.AsmrTheme

/**
 * 只负责"把窗口画出来"。
 *
 * 页面与状态在 `ui/ShellScreen.kt`、顶部控件在 `ui/TopBar.kt`——
 * 之前整个 Shell（含两个 ViewModel、迷你条、四层叠页）都塞在这个文件里，已经涨到 405 行，
 * 超过 AGENTS §4 的 400 行软线（workbuddy 审阅意见 ③）。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 状态栏/导航栏图标必须显式指定为浅色（R2 反馈 #5：状态栏时间、电量在深色页面上是黑的）。
        // `enableEdgeToEdge()` 无参版本是 auto：跟随**系统**夜间模式决定图标明暗，
        // 而本 app 固定深色、不跟随系统（Theme.kt）——系统是浅色模式时图标就被画成黑的。
        // SystemBarStyle.dark(scrim) = 深色背景 + 浅色图标，scrim 透明让页面自己铺底色。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            AsmrTheme {
                ShellScreen()
            }
        }
    }
}
