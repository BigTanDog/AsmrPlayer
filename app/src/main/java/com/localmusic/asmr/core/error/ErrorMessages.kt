package com.localmusic.asmr.core.error

import androidx.annotation.StringRes
import com.localmusic.asmr.R

/**
 * `ErrorCode → @StringRes` 的唯一映射（TDD §11.9）。
 *
 * **这里不写字符串本身**，只做映射：Composable 里 `stringResource(ErrorMessages.resOf(code))`
 * 取文案，同一个错误不可能出现三种说法。
 */
object ErrorMessages {

    @StringRes
    fun resOf(code: ErrorCode): Int = when (code) {
        ErrorCode.NETWORK -> R.string.error_network
        ErrorCode.SERVER -> R.string.error_server
        ErrorCode.RATE_LIMITED -> R.string.error_rate_limited
        ErrorCode.NOT_FOUND -> R.string.error_not_found
        ErrorCode.AUTH_REQUIRED -> R.string.error_auth_required
        ErrorCode.PERMISSION_LOST -> R.string.error_permission_lost
        ErrorCode.FOLDER_MISSING -> R.string.error_folder_missing
        ErrorCode.LOAD_FAILED -> R.string.error_load_failed
        ErrorCode.SOURCES_EXHAUSTED -> R.string.error_sources_exhausted
        ErrorCode.NOTIFICATION_DENIED -> R.string.error_notification_denied
        ErrorCode.NO_SPACE -> R.string.error_no_space
        ErrorCode.DOWNLOAD_FAILED -> R.string.error_download_failed
        ErrorCode.SAVE_FAILED -> R.string.error_save_failed
    }
}
