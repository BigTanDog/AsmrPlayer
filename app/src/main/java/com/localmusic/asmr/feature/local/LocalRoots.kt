package com.localmusic.asmr.feature.local

import com.localmusic.asmr.data.settings.SettingsStore

/**
 * 两个授权根的主键；同时用作进度主键前缀（`local:internal:...` / `local:sd:...`）。
 *
 * 值必须与 [SettingsStore] 的存储常量一致——播放进度按根隔离，改了会让旧记录对不上。
 */
const val ROOT_INTERNAL = SettingsStore.LOCAL_ROOT_INTERNAL
const val ROOT_SD = SettingsStore.LOCAL_ROOT_SD

/** 可切换的授权根（PRD FR-L2：上限 2 个） */
data class RootOption(val key: String, val name: String)

/**
 * 当前选中的根 + 两个根是否可用 → 实际生效的根。
 *
 * 顺序必须是这样：**先回落再写 state**。反过来的话 SD 卡被拔掉后，
 * 库已经切回内部存储，而"切换音乐库"对话框还高亮着 SD（S5 修复轮 #3）。
 * 只授权其中一个根时也要落到可用的那个，不能因为默认值是内部就停在"未授权"。
 */
internal fun effectiveRootKey(
    current: String,
    internalAvailable: Boolean,
    sdAvailable: Boolean,
): String {
    val key = SettingsStore.normalizeLocalRoot(current)
    return when {
        key == ROOT_SD && !sdAvailable -> ROOT_INTERNAL
        key == ROOT_INTERNAL && !internalAvailable && sdAvailable -> ROOT_SD
        else -> key
    }
}
