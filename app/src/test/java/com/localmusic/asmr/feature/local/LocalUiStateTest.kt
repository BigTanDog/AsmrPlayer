package com.localmusic.asmr.feature.local

import com.localmusic.asmr.data.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 本地页的两条状态规则（S5 修复轮 #3 / #4 的回归测试）。
 *
 * 两条都是"代码看着没问题、真机一转屏/一拔卡就露馅"的类型，所以把规则抽成纯函数再测。
 */
class LocalUiStateTest {

    @Test
    fun closingSearchClearsQuery() {
        val state = LocalUiState(searchOpen = true, query = "20wav")
        val closed = state.withSearchOpen(false)
        assertFalse(closed.searchOpen)
        // 只关栏不清词 = 列表被过滤着却没有入口恢复，就是这个 bug 的形态
        assertEquals("", closed.query)
    }

    @Test
    fun openingSearchKeepsExistingQuery() {
        val state = LocalUiState(searchOpen = false, query = "保留")
        val opened = state.withSearchOpen(true)
        assertTrue(opened.searchOpen)
        assertEquals("保留", opened.query)
    }

    @Test
    fun removedSdRootFallsBackToInternal() {
        assertEquals(
            ROOT_INTERNAL,
            effectiveRootKey(ROOT_SD, internalAvailable = true, sdAvailable = false),
        )
    }

    @Test
    fun availableRootsAreNotRewritten() {
        assertEquals(
            ROOT_SD,
            effectiveRootKey(ROOT_SD, internalAvailable = true, sdAvailable = true),
        )
        assertEquals(
            ROOT_INTERNAL,
            effectiveRootKey(ROOT_INTERNAL, internalAvailable = false, sdAvailable = false),
        )
    }

    @Test
    fun onlySdAuthorizedFallsBackToSd() {
        // 默认值是 internal，但内部未授权时不能停在"未授权"，要落到唯一可用的 SD（R14）
        assertEquals(
            ROOT_SD,
            effectiveRootKey(ROOT_INTERNAL, internalAvailable = false, sdAvailable = true),
        )
    }

    @Test
    fun unknownStoredKeyNormalizesToInternal() {
        // 旧版本/损坏的偏好值不能把本地页带到一个不存在的根
        assertEquals(
            ROOT_INTERNAL,
            effectiveRootKey("bogus", internalAvailable = true, sdAvailable = true),
        )
    }

    @Test
    fun rootKeysStayInSyncWithSettingsStore() {
        assertEquals(SettingsStore.LOCAL_ROOT_INTERNAL, ROOT_INTERNAL)
        assertEquals(SettingsStore.LOCAL_ROOT_SD, ROOT_SD)
    }
}
