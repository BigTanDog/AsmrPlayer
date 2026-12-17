package com.localmusic.asmr.feature.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R
import com.localmusic.asmr.data.remote.ReviewFilter
import com.localmusic.asmr.feature.settings.SettingsDivider
import com.localmusic.asmr.feature.settings.SettingsHint
import com.localmusic.asmr.feature.settings.SettingsRow
import com.localmusic.asmr.feature.settings.SettingsSection
import com.localmusic.asmr.ui.common.collectionLabel

/**
 * 设置页的「账号」区（PRD FR-A1 / FR-A4）。
 *
 * 从 `SettingsScreen` 拆出来的：那边已经 538 行。这里只放"长什么样"，
 * 登录/退出/选档的动作全在 [AccountViewModel]。
 */
fun LazyListScope.accountSection(
    state: AccountUiState,
    onAccountRowClick: () -> Unit,
    onCollectionRowClick: () -> Unit,
) {
    item {
        val expired = state.ready && !state.loggedIn && state.userName != null
        SettingsSection(stringResource(R.string.settings_section_account)) {
            SettingsRow(
                title = stringResource(R.string.account_row_title),
                value = when {
                    // 读盘期间显示占位：否则会先画"未登录"再跳成"已登录"
                    !state.ready -> "—"
                    state.loggedIn -> stringResource(
                        R.string.account_row_logged_in,
                        state.userName.orEmpty(),
                    )
                    state.userName != null -> stringResource(R.string.account_row_expired)
                    else -> stringResource(R.string.account_row_none)
                },
                valueColor = if (expired) MaterialTheme.colorScheme.error else null,
                onClick = onAccountRowClick,
            )
            // 只有两档都确认了才给这个选项：一档时给了也没有意义
            if (state.loggedIn && state.collectionChoices.size > 1) {
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_collection_list),
                    value = collectionLabel(state.collectionList),
                    onClick = onCollectionRowClick,
                )
            }
        }
        // 说明放在面板外面（设计稿：desc 是分组下方的灰字，不是行内第二行）
        SettingsHint(stringResource(R.string.account_login_hint))
    }
}

/**
 * 账号区的三个弹窗：登录 / 退出确认 / 选收藏档位。
 *
 * 登录成功时**必须把 `showLogin` 收回 false**：早先的做法只是让显示条件
 * （`showLogin && !loggedIn`）不成立，`showLogin` 一直是 true，于是用户后来点一次
 * 「退出登录」把 loggedIn 变回 false，登录框会当场自己弹回来。
 */
@Composable
fun AccountDialogs(
    viewModel: AccountViewModel,
    state: AccountUiState,
    showLogin: Boolean,
    showLogout: Boolean,
    showCollectionMenu: Boolean,
    onDismissLogin: () -> Unit,
    onDismissLogout: () -> Unit,
    onDismissCollection: () -> Unit,
) {
    LaunchedEffect(state.loggedIn) {
        if (state.loggedIn) onDismissLogin()
    }

    if (showLogin) {
        LoginDialog(
            loggingIn = state.loggingIn,
            errorRes = state.errorRes,
            onSubmit = viewModel::login,
            onDismiss = onDismissLogin,
        )
    }

    if (showLogout) {
        AlertDialog(
            onDismissRequest = onDismissLogout,
            title = { Text(stringResource(R.string.account_logout_confirm_title), fontSize = 14.sp) },
            text = { Text(stringResource(R.string.account_logout_confirm_message), fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = {
                    onDismissLogout()
                    viewModel.logout()
                }) {
                    Text(stringResource(R.string.account_logout), fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissLogout) {
                    Text(stringResource(R.string.account_cancel), fontSize = 12.sp)
                }
            },
        )
    }

    if (showCollectionMenu) {
        AlertDialog(
            onDismissRequest = onDismissCollection,
            title = { Text(stringResource(R.string.settings_collection_list), fontSize = 14.sp) },
            text = {
                Column {
                    state.collectionChoices.forEach { choice ->
                        Text(
                            text = collectionLabel(choice),
                            color = if (choice == state.collectionList) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            fontSize = 12.5.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setCollectionList(choice)
                                    onDismissCollection()
                                }
                                .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissCollection) {
                    Text(stringResource(R.string.account_cancel), fontSize = 12.sp)
                }
            },
        )
    }
}


