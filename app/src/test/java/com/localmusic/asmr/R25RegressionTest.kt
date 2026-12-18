package com.localmusic.asmr

import com.google.gson.Gson
import com.localmusic.asmr.data.remote.AsmrApi
import com.localmusic.asmr.data.remote.Mirrors
import com.localmusic.asmr.data.remote.dto.ItemNeighborsRequest
import com.localmusic.asmr.data.remote.dto.WorkDto
import com.localmusic.asmr.data.remote.dto.WorksResponse
import com.localmusic.asmr.feature.detail.DetailUiState
import com.localmusic.asmr.feature.detail.reconciled
import java.io.File
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * R25 详情页「相似作品」守门测试。
 *
 * 1. 接口契约：`POST api/recommender/item-neighbors`，请求体与 asmr.one 前端 `requestNeighbors()` 逐字一致
 *    （`itemId` 必须是数字 id；空数组要写出来）；响应解析成现有 `WorksResponse`；
 * 2. 纯逻辑：`reconciled()` 不把「相似作品」选中态冲掉；
 * 3. 接线：没有相似作品时不显示 chip；点了在详情页内切列表；列表复用 `WorkCard`、点卡片走 `onOpenWork`；
 *    ShellScreen 接成替换当前详情（返回回底页）；不放搜索/筛选/排序。
 */
class R25RegressionTest {

    private fun source(relative: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/java/com/localmusic/asmr/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到源码 src/main/java/com/localmusic/asmr/$relative")
    }

    private fun res(relative: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "src/main/res/$relative")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        throw AssertionError("找不到资源 src/main/res/$relative")
    }

    @Test
    fun requestBodyMatchesWebsite() {
        val json = Gson().toJson(ItemNeighborsRequest(itemId = 416809L))
        assertEquals(
            """{"keyword":"","itemId":416809,"localSubtitledWorks":[],"withPlaylistStatus":[]}""",
            json,
        )
    }

    @Test
    fun endpointMatchesWebsite() {
        val method = AsmrApi::class.java.declaredMethods.firstOrNull { it.name == "itemNeighbors" }
            ?: throw AssertionError("AsmrApi 里找不到 itemNeighbors")
        assertEquals(
            "api/recommender/item-neighbors",
            method.getAnnotation(POST::class.java)?.value,
        )
        assertTrue(
            "请求体必须带 @Body ItemNeighborsRequest",
            method.parameterAnnotations.any { it.any { a -> a is Body } },
        )
        assertFalse(
            "沿用现有规则：写/推荐类 POST 不重试（get-work-exist 是 GET 才重试）",
            Mirrors.shouldRetry(
                "POST",
                "https://${Mirrors.PLACEHOLDER_HOST}/api/recommender/item-neighbors".toHttpUrl(),
                null,
            ),
        )
    }

    @Test
    fun responseParsesIntoExistingWorkDto() {
        val json = """{"works":[
            {"id":416816,"title":"二人のエムデン","name":"アトリエメール","source_id":"RJ416816",
             "duration":300,"rate_average_2dp":4.5,"dl_count":10,"release":"2022-09-11",
             "mainCoverUrl":"https://cdn/cover.jpg","tags":[{"id":1,"name":"ASMR"}]}
        ],"pagination":{"currentPage":1,"pageSize":20,"totalCount":100}}"""
        val response = Gson().fromJson(json, WorksResponse::class.java)
        val works = response.works.orEmpty()
        assertEquals(1, works.size)
        val w = works[0]
        assertEquals(416816L, w.id)
        assertEquals("RJ416816", w.source_id)
        assertEquals("ASMR", w.tags?.firstOrNull()?.name)
        assertEquals(100, response.pagination?.totalCount)

        val empty = Gson().fromJson("""{"works":[],"pagination":{"totalCount":0}}""", WorksResponse::class.java)
        assertTrue(empty.works.orEmpty().isEmpty())
    }

    @Test
    fun selectingSimilarSurvivesReconcile() {
        val state = DetailUiState(
            work = WorkDto(id = 1L),
            neighbors = listOf(WorkDto(id = 2L, title = "相似")),
            showSimilar = true,
        ).reconciled()
        assertTrue("隐藏无SE 的 reconciled 不能把相似作品选中态冲掉", state.showSimilar)
        assertEquals(emptyList<WorkDto>(), DetailUiState(work = WorkDto(id = 1L)).neighbors)
    }

    @Test
    fun viewModelLoadsFirstPageOnlyAndHidesFailure() {
        val vm = source("feature/detail/DetailViewModel.kt")
        assertTrue(vm.contains("api.itemNeighbors(ItemNeighborsRequest(itemId = id))"))
        assertTrue("只请求一次首屏（id 为 0 时等详情合并后再补）", vm.contains("private var neighborsRequested = false"))
        assertTrue(vm.contains("if (neighborsRequested) return"))
        assertFalse(
            "只取首屏 20 条，不传 page/pageSize（网站同样只显示首屏）",
            vm.contains("page =") && vm.contains("ItemNeighborsRequest(") &&
                Regex("""ItemNeighborsRequest\([^)]*page""").containsMatchIn(vm),
        )
        assertTrue("失败只记日志、不弹错误条", vm.contains("Log.w(TAG, \"neighbors(\$id) fetch failed\", e)"))
        assertFalse("失败不写 error 状态（不挡详情主流程）", Regex("""neighbors.*error = """).containsMatchIn(vm))
        assertTrue(
            "切回格式组要退出相似作品列表",
            Regex("""fun selectGroup\(group: DetailGroup\) =\s*_state\.update \{ it\.copy\(group = group, showSimilar = false\) \}""")
                .containsMatchIn(vm),
        )
        assertTrue("没有相似作品时 selectSimilar 不动", vm.contains("if (_state.value.neighbors.isEmpty()) return"))
    }

    @Test
    fun chipOnlyWhenNeighborsExistAndSwitchesInPlace() {
        val screen = source("feature/detail/DetailScreen.kt")
        assertTrue(
            "「相似作品」chip 只在有数据时追加在格式 chips 之后",
            screen.contains("if (state.neighbors.isNotEmpty()) {") &&
                screen.contains("R.string.detail_chip_similar"),
        )
        assertTrue(
            "点在详情页内切列表：showSimilar 为 true 时渲染相似作品",
            screen.contains("if (state.showSimilar) {"),
        )
        assertTrue("列表复用在线页同一套 WorkCard", screen.contains("WorkCard("))
        assertTrue("点卡片回调 onOpenWork（交给 ShellScreen 换详情）", screen.contains("onClick = { onOpenWork(neighbor) }"))
        assertTrue("三态下载角标与在线页同源", screen.contains("status = statusOf(neighbor)"))
        assertTrue(
            "只有相似作品没有音轨时也要露出 chips 行",
            screen.contains("state.groups.isNotEmpty() || state.neighbors.isNotEmpty()"),
        )
        val similarBranch = screen.substringAfter("if (state.showSimilar) {").substringBefore("} else {")
        assertFalse("相似作品列表不放搜索", similarBranch.contains("search", ignoreCase = true))
        assertFalse("相似作品列表不放筛选/排序", similarBranch.contains("Chip") || similarBranch.contains("Filter"))
        assertEquals("相似作品", Regex("""name="detail_chip_similar">([^<]+)<""")
            .find(res("values/strings_detail.xml"))?.groupValues?.get(1))
    }

    @Test
    fun shellReplacesDetailSoBackReturnsToBasePage() {
        val shell = source("ui/ShellScreen.kt")
        assertTrue(
            "ShellScreen 把 onOpenWork 接成替换当前详情（单层叠加）；返回由 DetailScreen.onClose 回底页",
            shell.contains("onOpenWork = { detailWork = it }"),
        )
        val detailCall = shell.substringAfter("DetailScreen(").substringBefore("if (playerExpand.overlayVisible)")
        assertTrue("onOpenWork 必须在 DetailScreen(...) 调用内", detailCall.contains("onOpenWork = { detailWork = it }"))
    }
}
