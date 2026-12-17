package com.localmusic.asmr.data.remote

import com.localmusic.asmr.data.remote.dto.TrackNodeDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音轨树拍平：层级不固定、`type` 字符串未验证，所以分类必须双判据、路径必须保留
 * （字幕只在同目录匹配，少了 folderPath 就会串台）。
 */
class TrackTreeTest {

    private fun audio(title: String, hash: String? = "1/2") =
        TrackNodeDto(type = "audio", title = title, hash = hash, duration = 12.5, size = 1024)

    private fun folder(title: String, vararg children: TrackNodeDto) =
        TrackNodeDto(type = "folder", title = title, children = children.toList())

    @Test
    fun flattensNestedFoldersWithPath() {
        val tree = listOf(
            folder("mp3", audio("Tr1.mp3"), audio("Tr2.mp3")),
            folder("特典", folder("画像", TrackNodeDto(type = "image", title = "a.jpg"))),
        )

        val flat = TrackTree.flatten(tree)

        val audios = flat.filter { it.kind == TrackKind.AUDIO }
        assertEquals(2, audios.size)
        assertEquals("mp3", audios.first().folderPath)
        assertEquals("特典/画像", flat.first { it.kind == TrackKind.IMAGE }.folderPath)
    }

    @Test
    fun durationIsConvertedToMillis() {
        val flat = TrackTree.flatten(listOf(folder("mp3", audio("Tr1.mp3"))))
        assertEquals(12_500L, flat.first().durationMs)
    }

    @Test
    fun unknownTypeFallsBackToExtension() {
        // type 给了个没见过的值，但扩展名是 wav —— 仍要认成音频
        val node = TrackNodeDto(type = "whatever", title = "Tr3.wav", hash = "1/3")
        assertEquals(TrackKind.AUDIO, TrackTree.kindOf(node.type, node.title.orEmpty()))
    }

    @Test
    fun textTypeIsNotAutomaticallySubtitle() {
        // 实测：某作品 16 个 type=text 的节点全是 .txt 台本，一个 .vtt 都没有。
        // 若把 text 直接当字幕，「字幕 n」会显示 16 而点进去没有一句词。
        assertEquals(TrackKind.OTHER, TrackTree.kindOf("text", "01 魔性の義理娘の夜這い.txt"))
        assertEquals(TrackKind.SUBTITLE, TrackTree.kindOf("text", "01.mp3.vtt"))
        assertEquals(TrackKind.SUBTITLE, TrackTree.kindOf("text", "01.lrc"))
    }

    @Test
    fun otherTypeFallsBackToExtension() {
        // 实测 other 是 pdf；将来出现 .mp4 也要能认出来
        assertEquals(TrackKind.OTHER, TrackTree.kindOf("other", "Part00.pdf"))
        assertEquals(TrackKind.VIDEO, TrackTree.kindOf("other", "preview.mp4"))
    }

    @Test
    fun videoAndOtherAreDistinguished() {
        assertEquals(TrackKind.VIDEO, TrackTree.kindOfExtension("preview.mp4"))
        assertEquals(TrackKind.OTHER, TrackTree.kindOfExtension("readme.txt"))
        assertEquals(TrackKind.OTHER, TrackTree.kindOfExtension("no-extension"))
    }

    @Test
    fun depthLimitStopsRunawayNesting() {
        var node = audio("deep.mp3")
        repeat(12) { level -> node = folder("f$level", node) }

        // 默认上限 8 层，第 9 层之后的音频不会被收集到
        val flat = TrackTree.flatten(listOf(node))
        assertTrue(flat.isEmpty())
    }

    @Test
    fun playableQueueOnlyAudioWithHashInNaturalOrder() {
        val tree = listOf(
            folder(
                "mp3",
                audio("10.mp3", "1/10"),
                audio("2.mp3", "1/2"),
                TrackNodeDto(type = "text", title = "2.mp3.vtt"),
                audio("1.mp3", "1/1"),
            )
        )

        val queue = TrackTree.playableQueue(TrackTree.flatten(tree))

        assertEquals(listOf("1.mp3", "2.mp3", "10.mp3"), queue.map { it.title })
    }

    @Test
    fun audioWithoutHashIsExcludedFromQueue() {
        val flat = TrackTree.flatten(listOf(folder("mp3", audio("x.mp3", hash = null))))
        assertTrue(TrackTree.playableQueue(flat).isEmpty())
    }

    @Test
    fun blankUrlsBecomeNull() {
        val node = TrackNodeDto(
            type = "audio",
            title = "a.mp3",
            hash = "1/2",
            mediaStreamUrl = "  ",
            streamLowQualityUrl = "",
        )
        val flat = TrackTree.flatten(listOf(folder("mp3", node))).first()
        assertNull(flat.streamUrl)
        assertNull(flat.lowQualityUrl)
    }

    /**
     * S7：`mediaDownloadUrl` 以前被 `flatten` 直接丢掉，下载时就只能退回流地址。
     * 这条守门的是"字段透传"——它一断，下载任务的文件名与直链都会变差。
     */
    @Test
    fun downloadUrlIsKeptForEveryKind() {
        val node = TrackNodeDto(
            type = "audio",
            title = "Tr1.mp3",
            hash = "1/2",
            mediaStreamUrl = "https://cdn/stream/Tr1.mp3",
            mediaDownloadUrl = "https://cdn/download/Tr1.mp3",
        )
        val image = TrackNodeDto(
            type = "image",
            title = "01.jpg",
            hash = "1/9",
            mediaDownloadUrl = "https://cdn/download/01.jpg",
        )
        val flat = TrackTree.flatten(listOf(folder("mp3", node, image)))

        assertEquals("https://cdn/download/Tr1.mp3", flat.first { it.kind == TrackKind.AUDIO }.downloadUrl)
        assertEquals("https://cdn/download/01.jpg", flat.first { it.kind == TrackKind.IMAGE }.downloadUrl)
    }

    @Test
    fun blankDownloadUrlBecomesNull() {
        val node = TrackNodeDto(type = "audio", title = "a.mp3", hash = "1/2", mediaDownloadUrl = "  ")
        assertNull(TrackTree.flatten(listOf(folder("mp3", node))).first().downloadUrl)
    }
}
