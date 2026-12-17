package com.localmusic.asmr.feature.personal

import com.localmusic.asmr.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 系统播放列表的显示名（真机实测 2026-11-01）。
 *
 * 接口把账号自带的两个列表返回成 `__SYS_PLAYLIST_MARKED` / `__SYS_PLAYLIST_LIKED`，
 * 网页端显示「我标记的」「我喜欢的」。这两行英文直接甩给用户是明显的未完成品。
 */
class PlaylistNamesTest {

    @Test
    fun systemPlaylistsAreTranslated() {
        assertEquals(R.string.personal_sys_marked, PlaylistNames.resOf("__SYS_PLAYLIST_MARKED"))
        assertEquals(R.string.personal_sys_liked, PlaylistNames.resOf("__SYS_PLAYLIST_LIKED"))
    }

    @Test
    fun translationSurvivesCaseAndWhitespace() {
        assertEquals(R.string.personal_sys_marked, PlaylistNames.resOf(" __sys_playlist_marked "))
    }

    @Test
    fun userPlaylistsKeepTheirOwnName() {
        // 自建标签本来就是中文，不该被改
        assertNull(PlaylistNames.resOf("人妻"))
        assertNull(PlaylistNames.resOf("2024 新作评分 Top.1000"))
        assertNull(PlaylistNames.resOf(null))
        assertNull(PlaylistNames.resOf(""))
    }
}
