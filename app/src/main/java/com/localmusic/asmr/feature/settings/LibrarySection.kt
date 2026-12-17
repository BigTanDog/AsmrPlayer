package com.localmusic.asmr.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.localmusic.asmr.R
import com.localmusic.asmr.data.settings.SettingsStore

/**
 * 设置页「音乐库」分组（R14）。
 *
 * 拆出来是因为 SettingsScreen 已到 430 行（AGENTS §4 默认线 400）；这里只负责
 * "当前读取哪个根 + 切换 + 下载入口"，根授权与 SAF 选择器仍留在 SettingsScreen。
 */
@Composable
internal fun LibrarySection(
    rootName: String,
    sdName: String?,
    activeRootKey: String,
    downloadActiveCount: Int,
    downloadTotalCount: Int,
    onChangeInternal: () -> Unit,
    onChangeSd: () -> Unit,
    onManageSd: () -> Unit,
    onSwitchRoot: (String) -> Unit,
    onOpenDownloads: () -> Unit,
) {
    val internalActive =
        activeRootKey == SettingsStore.LOCAL_ROOT_INTERNAL && rootName.isNotBlank()
    val sdActive = activeRootKey == SettingsStore.LOCAL_ROOT_SD && sdName != null
    val activeSlot = stringResource(
        if (sdActive) R.string.settings_active_sd else R.string.settings_active_internal
    )
    val activeName = if (sdActive) sdName else rootName.takeIf { it.isNotBlank() }
    val trailing = when {
        rootName.isBlank() && sdName == null -> null
        activeName.isNullOrBlank() ->
            stringResource(R.string.settings_library_active_slot, activeSlot)

        else -> stringResource(R.string.settings_library_active, activeSlot, activeName)
    }

    SettingsSection(
        label = stringResource(R.string.settings_section_library),
        trailing = trailing,
    ) {
        SettingsRow(
            title = stringResource(R.string.settings_root),
            value = rootName.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.settings_root_none),
            active = internalActive,
            onClick = {
                // 未授权先去选目录；已授权且当前读取时，再点=更换
                if (rootName.isBlank() || internalActive) {
                    onChangeInternal()
                } else {
                    onSwitchRoot(SettingsStore.LOCAL_ROOT_INTERNAL)
                }
            },
        )
        SettingsDivider()
        SettingsRow(
            title = stringResource(R.string.settings_sd),
            value = sdName ?: stringResource(R.string.settings_sd_none),
            active = sdActive,
            onClick = {
                when {
                    sdName == null -> onChangeSd()
                    sdActive -> onManageSd()
                    else -> onSwitchRoot(SettingsStore.LOCAL_ROOT_SD)
                }
            },
        )
        // 下载页的第二个入口（用户 2026-11-04 要求）：顶栏那个只在有任务时出现，
        // 这里常驻，否则"清掉任务后想再进下载页"就没有入口了
        SettingsDivider()
        SettingsRow(
            title = stringResource(R.string.settings_download),
            value = when {
                downloadActiveCount > 0 ->
                    stringResource(R.string.settings_download_active, downloadActiveCount)

                downloadTotalCount > 0 ->
                    stringResource(R.string.settings_download_total, downloadTotalCount)

                else -> stringResource(R.string.settings_download_none)
            },
            onClick = onOpenDownloads,
        )
    }
    SettingsHint(stringResource(R.string.settings_library_switch_hint))
}
