package com.localmusic.asmr.feature.personal

import androidx.annotation.StringRes
import com.localmusic.asmr.R
import java.util.Locale

/**
 * 系统播放列表的显示名（真机实测 2026-11-01）。
 *
 * 接口把账号自带的两个列表原样返回成 `__SYS_PLAYLIST_MARKED` / `__SYS_PLAYLIST_LIKED`，
 * 用户看到的应该是中文：「我标记的」「我喜欢的」。网页端也是这么显示的。
 *
 * 只在**显示层**翻译，不改数据：`id` / `name` 原样保存，`filter`、去重、点进作品流全靠原值。
 */
internal object PlaylistNames {

    /** 返回 null 表示不是系统列表，用接口给的原名（用户自建的标签本来就是中文） */
    @StringRes
    fun resOf(raw: String?): Int? = when (raw?.trim()?.uppercase(Locale.ROOT)) {
        "__SYS_PLAYLIST_MARKED" -> R.string.personal_sys_marked
        "__SYS_PLAYLIST_LIKED" -> R.string.personal_sys_liked
        else -> null
    }
}
