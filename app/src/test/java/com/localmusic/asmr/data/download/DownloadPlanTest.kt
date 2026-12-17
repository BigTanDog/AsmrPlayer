package com.localmusic.asmr.data.download

import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.data.remote.TrackKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 下载清单的白名单（用户 2026-11-04 裁定，同日第二轮补充字幕规则）。
 *
 * 只下：选中的那一组音频（或 MP4）+ **与它们同名的字幕** + 全部图片 + 封面。
 * 台本 `.txt` 与 PDF **一律不进** —— 这条推翻 TDD §9.2 示例里的 `script/台本.txt`。
 */
class DownloadPlanTest {

    private fun track(
        title: String,
        kind: TrackKind,
        folder: String = "",
        size: Long = 100,
        url: String? = "https://cdn/$title",
    ) = FlatTrack(
        title = title,
        hash = "1/2",
        kind = kind,
        folderPath = folder,
        durationMs = 0,
        size = size,
        streamUrl = null,
        lowQualityUrl = null,
        downloadUrl = url,
    )

    private fun plan(
        tracks: List<FlatTrack>,
        includePrimary: (FlatTrack) -> Boolean = { it.title.endsWith(".mp3") },
        cover: String? = "https://api.asmr.one/api/cover/1.jpg?type=main",
    ) = DownloadPlan.from(
        tracks = tracks,
        includePrimary = includePrimary,
        workId = 1699648,
        sourceId = "RJ01699648",
        title = "标题",
        groupKey = "MP3",
        coverUrl = cover,
        resolveUrl = { it.downloadUrl },
    )

    @Test
    fun onlySelectedGroupAudioIsIncluded() {
        val result = plan(
            listOf(
                track("01.mp3", TrackKind.AUDIO, "mp3"),
                track("01.wav", TrackKind.AUDIO, "wav"),
            )
        )
        assertEquals(listOf("mp3/01.mp3"), result.sources.map { it.entryPath })
    }

    /** 图片仍然全量；字幕只留与所选音频同名的那些 */
    @Test
    fun subtitlesFollowAudioImagesAreFull() {
        val result = plan(
            listOf(
                track("01.mp3", TrackKind.AUDIO, "mp3"),
                track("01.mp3.vtt", TrackKind.SUBTITLE, "mp3"),
                track("01_特典.jpg", TrackKind.IMAGE, "特典"),
                track("02_特典.png", TrackKind.IMAGE, "特典"),
            )
        )
        assertEquals(
            listOf("mp3/01.mp3", "mp3/01.mp3.vtt", "特典/01_特典.jpg", "特典/02_特典.png"),
            result.sources.map { it.entryPath },
        )
        assertEquals(0, result.subtitlesSkipped)
    }

    /**
     * 真机实测结构（RJ01712091）：选 MP3 时 `wav/` 与 `無SE/` 里只有 `*.wav.vtt`。
     * 这些字幕永远配不上 mp3 音频，跟着打包只会让解压出来多两套用不上的字幕。
     */
    @Test
    fun wav与无SE的字幕不会跟着mp3一起下() {
        val result = plan(
            listOf(
                track("Track01.mp3", TrackKind.AUDIO, "mp3"),
                track("Track01.mp3.vtt", TrackKind.SUBTITLE, "mp3"),
                track("Track01.wav.vtt", TrackKind.SUBTITLE, "wav"),
                track("Track01.wav.vtt", TrackKind.SUBTITLE, "無SE"),
                track("插圖.png", TrackKind.IMAGE, "插圖"),
            )
        )
        assertEquals(
            listOf("mp3/Track01.mp3", "mp3/Track01.mp3.vtt", "插圖/插圖.png"),
            result.sources.map { it.entryPath },
        )
        assertEquals("有两条与 mp3 无关的字幕被跳过", 2, result.subtitlesSkipped)
    }

    /** 只有一个扩展名的差别也算"不同名"：`01.mp3.noSE.vtt` 是另一种混音版，不配 mp3 */
    @Test
    fun 同名但多一段后缀的字幕也不要() {
        val result = plan(
            listOf(
                track("01.mp3", TrackKind.AUDIO, "mp3"),
                track("01.mp3.vtt", TrackKind.SUBTITLE, "mp3"),
                track("01.mp3.noSE.vtt", TrackKind.SUBTITLE, "無SE"),
            )
        )
        assertEquals(listOf("mp3/01.mp3", "mp3/01.mp3.vtt"), result.sources.map { it.entryPath })
    }

    /** 选 WAV 时反过来只留 wav 的字幕 */
    @Test
    fun 选wav时保留wav字幕() {
        val result = plan(
            listOf(
                track("01.mp3", TrackKind.AUDIO, "mp3"),
                track("01.mp3.vtt", TrackKind.SUBTITLE, "mp3"),
                track("01.wav", TrackKind.AUDIO, "wav"),
                track("01.wav.vtt", TrackKind.SUBTITLE, "wav"),
            ),
            includePrimary = { it.title.endsWith(".wav") },
        )
        assertEquals(listOf("wav/01.wav", "wav/01.wav.vtt"), result.sources.map { it.entryPath })
    }

    /** 大小写不同也要配上：接口给的 RJ 号与扩展名大小写并不稳定 */
    @Test
    fun 字幕配对忽略大小写() {
        val result = plan(
            listOf(
                track("Track01.MP3", TrackKind.AUDIO, "mp3"),
                track("track01.mp3.VTT", TrackKind.SUBTITLE, "mp3"),
            ),
            // 默认谓词按小写 `.mp3` 结尾判，这里大小写混排，直接按类型选
            includePrimary = { it.kind == TrackKind.AUDIO },
        )
        assertEquals(2, result.sources.size)
        assertEquals(0, result.subtitlesSkipped)
    }

    /**
     * 字幕命名与音频名无关时**退回全量**。
     *
     * 有些作品（尤其只有 MP4 的）字幕叫 `sub01.zh.vtt`，严格按名筛会一条都不剩——
     * 那时宁可多下几条，也不能让用户拿到没有字幕的包。
     */
    @Test
    fun 字幕名对不上时退回全量() {
        val result = plan(
            listOf(
                track("01.mp3", TrackKind.AUDIO, "mp3"),
                track("sub01.zh.vtt", TrackKind.SUBTITLE, "字幕"),
            )
        )
        assertEquals(listOf("mp3/01.mp3", "字幕/sub01.zh.vtt"), result.sources.map { it.entryPath })
        assertEquals(0, result.subtitlesSkipped)
    }

    /** 用户裁定：台本、PDF 不要。这条一旦被"顺手改回全量"就会悄悄多下几十个文件。 */
    @Test
    fun textAndOtherKindsAreExcluded() {
        val result = plan(
            listOf(
                track("01.mp3", TrackKind.AUDIO, "mp3"),
                track("台本.txt", TrackKind.OTHER, "script"),
                track("说明.pdf", TrackKind.OTHER, "script"),
            )
        )
        assertEquals(listOf("mp3/01.mp3"), result.sources.map { it.entryPath })
    }

    @Test
    fun videoIsIncludedOnlyWhenSelected() {
        val all = listOf(track("01.mp4", TrackKind.VIDEO, "mp4"))
        assertTrue(plan(all, includePrimary = { it.kind == TrackKind.VIDEO }).sources.isNotEmpty())
        assertTrue(plan(all, includePrimary = { it.kind == TrackKind.AUDIO }).sources.isEmpty())
    }

    @Test
    fun folderStructureIsPreserved() {
        val result = plan(listOf(track("01.mp3", TrackKind.AUDIO, "特典/音声")))
        assertEquals("特典/音声/01.mp3", result.sources.first().entryPath)
        assertEquals("RJ01699648_标题", result.dirName)
        assertEquals("RJ01699648_标题.zip", result.zipName)
        assertEquals("1699648_MP3", result.taskId)
    }

    @Test
    fun sizeIsSummedAndUnknownSizesDisablePercent() {
        val known = plan(
            listOf(
                track("01.mp3", TrackKind.AUDIO, size = 100),
                track("02.mp3", TrackKind.AUDIO, size = 200),
            )
        )
        assertEquals(300L, known.bytesTotal)
        assertTrue(known.sizesKnown)

        val unknown = plan(listOf(track("03.mp3", TrackKind.AUDIO, size = 0)))
        assertEquals(0L, unknown.bytesTotal)
        assertFalse("有一条不知道体积就不能报百分比", unknown.sizesKnown)
    }

    /** 取不到地址的条目跳过，不能让整个任务炸掉 */
    @Test
    fun unreachableUrlIsSkipped() {
        val result = plan(
            listOf(
                track("01.mp3", TrackKind.AUDIO, "mp3", url = null),
                track("02.mp3", TrackKind.AUDIO, "mp3"),
            )
        )
        assertEquals(listOf("mp3/02.mp3"), result.sources.map { it.entryPath })
    }

    @Test
    fun coverIsSeparateFromSources() {
        val result = plan(listOf(track("01.mp3", TrackKind.AUDIO)))
        assertEquals("https://api.asmr.one/api/cover/1.jpg?type=main", result.coverUrl)
        assertTrue(result.sources.none { it.entryPath.contains("cover") })

        assertNull(plan(listOf(track("01.mp3", TrackKind.AUDIO)), cover = "  ").coverUrl)
    }

    /** `source_id` 可空：目录名要退回 work{id}，否则会变成 `null_标题` */
    @Test
    fun blankSourceIdFallsBackToWorkId() {
        val result = DownloadPlan.from(
            tracks = listOf(track("01.mp3", TrackKind.AUDIO)),
            includePrimary = { true },
            workId = 1699648,
            sourceId = null,
            title = "标题",
            groupKey = "MP3",
            coverUrl = null,
            resolveUrl = { it.downloadUrl },
        )
        assertEquals("work1699648_标题", result.dirName)
    }

    /** Gson 缺字段给 null，接口给空串时是 "" —— 两种都要回退，别产出 `file_标题` */
    @Test
    fun 空串sourceId也回退到workId() {
        val result = DownloadPlan.from(
            tracks = listOf(track("01.mp3", TrackKind.AUDIO)),
            includePrimary = { true },
            workId = 1699648,
            sourceId = "   ",
            title = "标题",
            groupKey = "MP3",
            coverUrl = null,
            resolveUrl = { it.downloadUrl },
        )
        assertEquals("work1699648_标题", result.dirName)
    }
}
