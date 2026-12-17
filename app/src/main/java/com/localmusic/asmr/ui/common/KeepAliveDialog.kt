package com.localmusic.asmr.ui.common

import android.os.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.localmusic.asmr.R

/**
 * 后台保活引导（PRD FR-P13）。
 *
 * **不做自动跳转**：各家 ROM 的省电页 Intent 不一样，猜错就是闪退。
 * 只跳到「本应用详情页」，剩下的路径用文字写清楚。
 *
 * 文案分两套：小米系（MIUI / HyperOS）写具体菜单路径，其它机型写通用路径。
 * 只有小米那套提到「澎湃 OS」——在 LG / 原生 Android 上显示那段话会让人找不存在的菜单。
 */
@Composable
fun KeepAliveDialog(onDismiss: () -> Unit, onOpenSettings: () -> Unit) {
    val miuiLike = remember { isMiuiLike() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.keepalive_title)) },
        text = {
            Text(
                text = stringResource(if (miuiLike) R.string.keepalive_desc else R.string.keepalive_desc_generic),
                fontSize = 12.5.sp,
                lineHeight = 20.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.keepalive_open_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.keepalive_later))
            }
        },
    )
}

/** 只按厂商/品牌判，不猜 ROM 版本：判错的代价只是文案不够具体，不会导致跳转失败 */
private fun isMiuiLike(): Boolean {
    val manufacturer = Build.MANUFACTURER.lowercase()
    val brand = Build.BRAND.lowercase()
    return manufacturer.contains("xiaomi") ||
        brand.contains("xiaomi") ||
        brand.contains("redmi") ||
        brand.contains("poco")
}
