package com.localmusic.asmr.ui.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R18 回归：搜索框「点别处取消选中」（用户 2026-11-21 反馈）。
 *
 * 判定是纯函数，正反例都断言；接线（两个搜索框都挂了这个兜底）用源码切片守门，
 * 与 R4/R11/R15 的写法一致。
 */
class FocusDismissTest {

    /** 模拟在线页布局：上方搜索框、下方列表 */
    private val field = Rect(left = 24f, top = 300f, right = 900f, bottom = 420f)

    @Test
    fun tapInsideFieldKeepsFocus() {
        assertFalse("点框内不许清焦点", shouldClearFocus(field, Offset(400f, 360f)))
        assertFalse("点框内文字区也不许清焦点", shouldClearFocus(field, Offset(60f, 305f)))
    }

    @Test
    fun tapOutsideFieldClearsFocus() {
        assertTrue("点上方 chips 要清焦点", shouldClearFocus(field, Offset(400f, 100f)))
        assertTrue("点下方列表要清焦点", shouldClearFocus(field, Offset(400f, 900f)))
        assertTrue("点右侧「搜索」按钮要清焦点", shouldClearFocus(field, Offset(960f, 360f)))
        assertTrue("点左侧留白要清焦点", shouldClearFocus(field, Offset(4f, 360f)))
    }

    @Test
    fun fieldEdgesAreTreatedAsInside() {
        assertFalse("左上角属于框内", shouldClearFocus(field, Offset(field.left, field.top)))
        assertFalse("右下角内侧属于框内", shouldClearFocus(field, Offset(field.right - 0.5f, field.bottom - 0.5f)))
        assertTrue("右下角外侧一像素属于框外", shouldClearFocus(field, Offset(field.right + 0.5f, field.bottom + 0.5f)))
    }

    /** 两个搜索框都必须接上兜底，否则"点别处不取消"会原地复发 */
    @Test
    fun bothSearchScreensWireTheGuard() {
        val online = source("feature/online/OnlineScreen.kt")
        assertTrue("在线页根节点要挂 clearFocusOnTapOutside", online.contains("clearFocusOnTapOutside { searchField }"))
        assertTrue("在线页搜索框要上报坐标", online.contains("onGloballyPositioned { searchField = it }"))

        val local = source("feature/local/LocalScreen.kt")
        assertTrue("本地页根节点要挂 clearFocusOnTapOutside", local.contains("clearFocusOnTapOutside { searchField }"))
        assertTrue("本地页搜索框要上报坐标", local.contains("onGloballyPositioned { searchField = it }"))
    }

    private fun source(relative: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }
}
