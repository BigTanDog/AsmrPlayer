package com.localmusic.asmr.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.localmusic.asmr.R
import com.localmusic.asmr.appContainer
import com.localmusic.asmr.core.error.ErrorCode
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.data.remote.ReviewFilter
import com.localmusic.asmr.feature.account.AccountDialogs
import com.localmusic.asmr.feature.account.AccountViewModel
import com.localmusic.asmr.feature.account.accountSection
import com.localmusic.asmr.ui.common.KeepAliveDialog
import com.localmusic.asmr.ui.common.MirrorDialog
import com.localmusic.asmr.ui.common.OverlayTopBar
import com.localmusic.asmr.ui.common.blockTouchesBelow

/** Android 13（TIRAMISU）之前没有 POST_NOTIFICATIONS 运行时权限，一律视为已授权 */
private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/**
 * 设置页（PRD §4.7 / §5.2）。
 *
 * 形态是**全屏覆盖层**而不是新 Activity/NavHost：底下的本地/在线列表不离开组合，
 * 返回时滚动位置天然保留（`decisions/011`）。
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onClose: () -> Unit,
    onOpenAppSettings: () -> Unit,
    /** 下载页入口的副标题数据：进行中数量与总任务数（都来自引擎，设置页不自己数） */
    downloadActiveCount: Int = 0,
    downloadTotalCount: Int = 0,
    onOpenDownloads: () -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var showMirror by remember { mutableStateOf(false) }
    var showKeepAlive by remember { mutableStateOf(false) }
    var sdMenu by remember { mutableStateOf(false) }
    var notificationAsked by remember { mutableStateOf(false) }

    // 账号（P3）：登录/退出/收藏页选项都在这一处，凭据本身归 `AuthStore`，这里只读状态
    val accountViewModel: AccountViewModel = viewModel(
        factory = AccountViewModel.factory(context.appContainer)
    )
    val accountState by accountViewModel.state.collectAsState()
    // 弹窗开合要熬过转屏（`rememberSaveable`）：转屏后弹窗还在、账号名还在；
    // 密码故意用 `remember`，转屏即清空（见 LoginDialog）
    var showLogin by rememberSaveable { mutableStateOf(false) }
    var showLogout by rememberSaveable { mutableStateOf(false) }
    var showCollectionMenu by rememberSaveable { mutableStateOf(false) }
    // 关于（R12）：两个都 rememberSaveable，转屏后弹窗还开着（与上面几个弹窗同一口径）；
    // 枚举是 Serializable，Bundle 存得下，不用额外写 Saver
    var aboutMenu by rememberSaveable { mutableStateOf(false) }
    var aboutPage by rememberSaveable { mutableStateOf<AboutPage?>(null) }

    val internalPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            takePersist(context, uri)
            viewModel.setInternalRoot(uri)
        }
    }
    val sdPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            takePersist(context, uri)
            viewModel.setSdRoot(uri)
        }
    }

    var notificationGranted by remember { mutableStateOf(hasNotificationPermission(context)) }

    // 授权回调必须写回状态：空 lambda 会让用户点完授权那行还是红的（S5 修复轮 #5）
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notificationGranted = granted }

    // 从系统设置里手动开完权限再回来，同样要刷新
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationGranted = hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    BackHandler(onBack = onClose)

    // 设置页同样叠在列表之上，空白区兜底吃点击（与播放页同一个坑，用户反馈 #3）
    Column(
        modifier = Modifier
            .fillMaxSize()
            .blockTouchesBelow()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        OverlayTopBar(title = stringResource(R.string.action_settings), onBack = onClose)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // 分组自带横向留白（设计稿 slabel 20 / panel 16），这里只负责底部别贴死
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp),
        ) {
            // 账号放在最上面：草稿第 12 屏就是这么排的，而且它是唯一会"改变在线页长相"的开关
            accountSection(
                state = accountState,
                onAccountRowClick = {
                    if (accountState.loggedIn) {
                        showLogout = true
                    } else {
                        accountViewModel.clearError()
                        showLogin = true
                    }
                },
                onCollectionRowClick = { showCollectionMenu = true },
            )

            item {
                LibrarySection(
                    rootName = state.rootName,
                    sdName = state.sdName,
                    activeRootKey = state.activeRootKey,
                    downloadActiveCount = downloadActiveCount,
                    downloadTotalCount = downloadTotalCount,
                    onChangeInternal = { internalPicker.launch(null) },
                    onChangeSd = { sdPicker.launch(null) },
                    onManageSd = { sdMenu = true },
                    onSwitchRoot = viewModel::setActiveRoot,
                    onOpenDownloads = onOpenDownloads,
                )
            }

            item {
                SettingsSection(stringResource(R.string.settings_section_playback)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_stop_on_task_removed),
                        desc = stringResource(R.string.settings_stop_on_task_removed_desc),
                        checked = state.stopOnTaskRemoved,
                        onCheckedChange = viewModel::setStopOnTaskRemoved,
                    )
                }
            }

            item {
                SettingsSection(stringResource(R.string.settings_section_online)) {
                    SettingsRow(
                        title = stringResource(R.string.settings_mirror),
                        value = state.domain.ifBlank { stringResource(R.string.online_line_unset) } +
                            if (state.manualFailing) stringResource(R.string.online_line_failing) else "",
                        valueColor = if (state.manualFailing) MaterialTheme.colorScheme.error else null,
                        onClick = { showMirror = true },
                    )
                    // R19：无效果音（无SE）音频的处理。默认关——关着只在详情页挂「无SE」标签，
                    // 打开才真的隐藏（并连带少下这些文件）
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_hide_no_se),
                        desc = stringResource(R.string.settings_hide_no_se_desc),
                        checked = state.hideNoSe,
                        onCheckedChange = viewModel::setHideNoSe,
                    )
                }
            }

            item {
                SettingsSection(stringResource(R.string.settings_section_lyric)) {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_prefer_chinese),
                        desc = stringResource(R.string.settings_prefer_chinese_desc),
                        checked = state.preferChineseLyric,
                        onCheckedChange = viewModel::setPreferChineseLyric,
                    )
                }
            }

            item {
                SettingsSection(stringResource(R.string.settings_section_background)) {
                    // PRD §4.7：保活引导要强调，它决定熄屏后能不能接着播
                    KeepAliveRow(onClick = { showKeepAlive = true })
                    SettingsDivider()
                    SettingsRow(
                        title = stringResource(R.string.settings_notification),
                        value = if (notificationGranted) {
                            stringResource(R.string.settings_notification_on)
                        } else {
                            stringResource(ErrorMessages.resOf(ErrorCode.NOTIFICATION_DENIED))
                        },
                        valueColor = if (notificationGranted) null else MaterialTheme.colorScheme.error,
                        onClick = {
                            if (notificationGranted) {
                                onOpenAppSettings()
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationAsked) {
                                notificationAsked = true
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                // 已经拒过一次：系统不会再弹，只能引导去应用设置
                                onOpenAppSettings()
                            }
                        },
                    )
                }
            }

            // 最下方「关于」（R12）：作者说 / 检测更新 / 免责声明都从这个弹窗进。
            // 版本号挪进行尾的 value —— 原来那行孤立的小字和这里重复（同一份 PackageManager 读数）
            item {
                SettingsSection(stringResource(R.string.settings_section_about)) {
                    SettingsRow(
                        title = stringResource(R.string.about_entry),
                        value = stringResource(R.string.settings_version, versionName),
                        onClick = { aboutMenu = true },
                    )
                }
            }
        }
    }

    if (showMirror) {
        MirrorDialog(
            current = state.domain,
            // R23：只有保存过第一条正确线路（默认线路已绑定）才显示「恢复默认线路」
            canRestoreDefault = !state.mirrorDefault.isNullOrBlank(),
            onDismiss = { showMirror = false },
            onSave = { domain ->
                val ok = viewModel.saveMirror(domain)
                if (ok) showMirror = false
                ok
            },
            onRestoreDefault = {
                viewModel.restoreDefaultMirror()
                showMirror = false
            },
        )
    }

    if (showKeepAlive) {
        KeepAliveDialog(
            onDismiss = {
                showKeepAlive = false
                viewModel.markKeepaliveShown()
            },
            onOpenSettings = {
                showKeepAlive = false
                viewModel.markKeepaliveShown()
                onOpenAppSettings()
            },
        )
    }

    if (sdMenu) {
        AlertDialog(
            onDismissRequest = { sdMenu = false },
            title = { Text(stringResource(R.string.settings_sd), fontSize = 14.sp) },
            text = { Text(state.sdName.orEmpty(), fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = {
                    sdMenu = false
                    sdPicker.launch(null)
                }) {
                    Text(stringResource(R.string.settings_sd_change), fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    sdMenu = false
                    viewModel.clearSdRoot()
                }) {
                    Text(stringResource(R.string.settings_sd_remove), fontSize = 12.sp)
                }
            },
        )
    }

    AccountDialogs(
        viewModel = accountViewModel,
        state = accountState,
        showLogin = showLogin,
        showLogout = showLogout,
        showCollectionMenu = showCollectionMenu,
        onDismissLogin = {
            showLogin = false
            accountViewModel.clearError()
        },
        onDismissLogout = { showLogout = false },
        onDismissCollection = { showCollectionMenu = false },
    )

    // 关于（R12）：三选一 → 具体一页。两种弹窗不同时开着（叠两层会双份遮罩），
    // 关掉内页回到三选一，三选一再关才是退出——与设置子页的手感一致
    if (aboutMenu) {
        AboutMenuDialog(
            versionName = versionName,
            onDismiss = { aboutMenu = false },
            onOpen = { page ->
                aboutMenu = false
                aboutPage = page
            },
        )
    }
    aboutPage?.let { page ->
        AboutContentDialog(
            page = page,
            onDismiss = {
                aboutPage = null
                aboutMenu = true
            },
        )
    }
}



private fun takePersist(context: android.content.Context, uri: android.net.Uri) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
    }
}


