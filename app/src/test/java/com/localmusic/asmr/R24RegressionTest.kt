package com.localmusic.asmr

import com.google.gson.Gson
import com.localmusic.asmr.data.remote.AsmrApi
import com.localmusic.asmr.data.remote.Mirrors
import com.localmusic.asmr.data.remote.dto.PlaylistWorksRequest
import com.localmusic.asmr.data.remote.dto.PlaylistsResponseDto
import java.io.File
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * R24 播放列表收藏（加入 / 移出）守门测试。
 *
 * 1. 接口契约：路径、参数名、`version=2`、写接口 body 字段与网站前端包 `app.c5f7e7ac.js` 逐字一致
 *    （`id` 是 String、`works` 是数字数组），且写接口仍不进 `Mirrors.shouldRetry` 白名单；
 * 2. 数据：`PlaylistDto.exist` 能解析（缺省为 null）；
 * 3. 接线：未登录不显示爱心；弹窗复用中文系统名与绿色 ✓；收藏成功通知刷新播放列表页 / 标签流；
 *    收藏状态不落本地（无 DataStore / SettingsStore 依赖）。
 */
class R24RegressionTest {

    private fun source(relative: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    private fun apiMethod(name: String): java.lang.reflect.Method =
        AsmrApi::class.java.declaredMethods.firstOrNull { it.name == name }
            ?: throw AssertionError("AsmrApi 里找不到方法 $name")

    private fun queryNames(name: String): List<String> =
        apiMethod(name).parameterAnnotations.flatMap { annotations ->
            annotations.filterIsInstance<Query>().map { it.value }
        }

    @Test
    fun statusEndpointMatchesWebsite() {
        val method = apiMethod("workPlaylistStatus")
        assertEquals(
            "api/playlist/get-work-exist-status-in-my-playlists",
            method.getAnnotation(GET::class.java)?.value,
        )
        assertEquals(
            "弹窗列表与勾选态来自网站同款接口，参数名必须逐字一致（workID 大小写敏感）",
            listOf("workID", "page", "pageSize", "version"),
            queryNames("workPlaylistStatus"),
        )
    }

    @Test
    fun addAndRemoveEndpointsMatchWebsite() {
        val add = apiMethod("addWorksToPlaylist")
        val remove = apiMethod("removeWorksFromPlaylist")
        assertEquals("api/playlist/add-works-to-playlist", add.getAnnotation(POST::class.java)?.value)
        assertEquals("api/playlist/remove-works-from-playlist", remove.getAnnotation(POST::class.java)?.value)
        assertTrue(
            "两个写接口都带 @Body PlaylistWorksRequest",
            add.parameterAnnotations.any { it.any { a -> a is Body } } &&
                remove.parameterAnnotations.any { it.any { a -> a is Body } },
        )
    }

    @Test
    fun workRequestSerializesLikeWebsite() {
        val json = Gson().toJson(PlaylistWorksRequest(id = "9f1c-playlist", works = listOf(1699648L)))
        assertEquals("""{"id":"9f1c-playlist","works":[1699648]}""", json)
    }

    @Test
    fun playlistDtoParsesExistField() {
        val dto = Gson().fromJson(
            """{"playlists":[
                {"id":"p1","name":"__SYS_PLAYLIST_LIKED","works_count":599,"exist":true},
                {"id":"p2","name":"人妻","works_count":141}
            ],"pagination":{"currentPage":1,"pageSize":20,"totalCount":2}}""",
            PlaylistsResponseDto::class.java,
        )
        assertEquals(true, dto.playlists!![0].exist)
        assertEquals(599, dto.playlists!![0].works_count)
        assertNull("普通 get-playlists 不带 exist，缺省就是 null", dto.playlists!![1].exist)
    }

    @Test
    fun playlistWritesAreNeverRetried() {
        val add = "https://${Mirrors.PLACEHOLDER_HOST}/api/playlist/add-works-to-playlist".toHttpUrl()
        val remove = "https://${Mirrors.PLACEHOLDER_HOST}/api/playlist/remove-works-from-playlist".toHttpUrl()
        assertFalse(
            "写接口不重试：重放一次加入/移除请求可能重复生效（Mirrors.shouldRetry 白名单只有登录 POST）",
            Mirrors.shouldRetry("POST", add, null),
        )
        assertFalse(Mirrors.shouldRetry("POST", remove, null))
    }

    @Test
    fun heartIsHiddenWhenNotLoggedInAndShownFromState() {
        val screen = source("feature/detail/DetailScreen.kt")
        assertTrue(screen.contains("showFavorite = favorite.loggedIn"))
        assertTrue(screen.contains("favorited = favorite.favorited"))
        assertTrue(screen.contains("onFavoriteClick = favoriteViewModel::openDialog"))
        val header = source("feature/detail/DetailHeader.kt")
        assertTrue(header.contains("Icons.Filled.Favorite"))
        assertTrue(header.contains("Icons.Filled.FavoriteBorder"))
        assertTrue(
            "爱心在元信息 Row 的末端，距右边缘固定距离（Row end 4dp + IconButton 内边距 12dp = 16dp）",
            header.contains("padding(start = 16.dp, end = 4.dp)") &&
                header.contains("modifier = Modifier.weight(1f)"),
        )
        assertTrue(
            "只有 showFavorite 为 true 才渲染爱心图标",
            Regex("""if \(showFavorite\)\s*\{\s*IconButton\(onClick = onFavoriteClick\)""")
                .containsMatchIn(header),
        )
        val vm = source("feature/detail/FavoritePlaylistsViewModel.kt")
        assertTrue(
            "登录态不是 LoggedIn 时清空并关闭弹窗（未登录看不见爱心弹窗）",
            vm.contains("FavoritePlaylistsUiState(loggedIn = false)"),
        )
    }

    @Test
    fun dialogUsesTranslatedNamesGreenCheckAndStaysOpen() {
        val dialog = source("feature/detail/FavoritePlaylistDialog.kt")
        assertTrue("系统列表名复用 PlaylistNames", dialog.contains("PlaylistNames.resOf(playlist.name)"))
        assertTrue("绿色 ✓ 复用现有绿色 BADGE_LOCAL", dialog.contains("BADGE_LOCAL"))
        assertTrue(dialog.contains("Icons.Filled.Check"))
        assertFalse("弹窗里不提供新建播放列表（用户确认口径）", dialog.contains("create-playlist"))
        val vm = source("feature/detail/FavoritePlaylistsViewModel.kt")
        assertTrue("toggle 走 add/remove 两个网站接口", vm.contains("api.addWorksToPlaylist(body)") && vm.contains("api.removeWorksFromPlaylist(body)"))
        assertTrue("成功后保持打开：不关对话框，只清 pending 与发提示", vm.contains("notice = FavoriteNotice.Changed"))
        assertTrue("失败回滚 exist 与计数", vm.contains("applyExist(it.items, id, !add)"))
        assertFalse("收藏状态不落本地持久化（不做假收藏）", vm.contains("SettingsStore") || vm.contains("DataStore"))
    }

    @Test
    fun favoriteChangesRefreshPlaylistsAndPlaylistFeeds() {
        val container = source("di/AppContainer.kt")
        assertTrue(container.contains("val favoriteRevision: StateFlow<Int>"))
        assertTrue(container.contains("fun notifyFavoritesChanged()"))
        val screen = source("feature/detail/DetailScreen.kt")
        assertTrue("写成功通过容器信号通知刷新", screen.contains("container::notifyFavoritesChanged"))
        val playlists = source("feature/personal/PlaylistViewModel.kt")
        assertTrue(
            "播放列表页收到收藏变更才重取（drop(1) 保证无变化时不重取）",
            playlists.contains("favoriteRevision.drop(1).collect { refresh() }"),
        )
        val feed = source("feature/feed/WorksFeedViewModel.kt")
        assertTrue(
            "只有 Playlist 源随收藏变更刷新；作品流 / 收藏页不动",
            feed.contains("if (source is FeedSource.Playlist) refresh()"),
        )
        val pages = source("ui/PersonalPages.kt")
        assertEquals(
            "三个工厂（收藏页 / 播放列表页 / 标签流页）都要传入 favoriteRevision",
            3,
            Regex("""favoriteRevision = container\.favoriteRevision""").findAll(pages).count(),
        )
    }
}
