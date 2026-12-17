package com.localmusic.asmr.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「无SE」判定的回归测试（R19）。
 *
 * 规则照搬 asmr.one 官方前端：名字里**同时**出现否定词（no/cut/无/無/なし/less/カット）
 * 与效果音词（se/效果音/音效/効果音）即判为无SE，位置不限、不要求相邻。
 *
 * 用例分三档：
 * ① 用户 2026-11-21 列出的真实目录名（漏一个就等于没做）；
 * ② 官方 JS 里能反推出来的形态（`cut` / `less` / 全角）；
 * ③ **反例**——带效果音的版本、以及被 `se` 子串顺带命中的英文词，必须判 false。
 */
class NoSeFilterTest {

    private fun track(
        title: String,
        folder: String = "",
        kind: TrackKind = TrackKind.AUDIO,
    ) = FlatTrack(
        title = title,
        hash = "h",
        kind = kind,
        folderPath = folder,
        durationMs = 1000L,
        size = 10L,
        streamUrl = null,
        lowQualityUrl = null,
    )

    // ---------------- ① 用户列出的真实写法 ----------------

    @Test
    fun `用户列出的无SE 目录名全部命中`() {
        val names = listOf(
            "noSE",
            "02_無SE",
            "02_正片『無SE音效 WAV』",
            "MP3_无效果音",
            "无音效",
            "SE無し(mp3)",
            "03_SEなし版",
            "mp3_NoSE",
            "効果音なし",
            "SE無し",
            "无SE　mp3",
            "3_SEなし",
            "SEなしmp3",
            "SEなし",
        )
        names.forEach { name ->
            assertTrue("应判为无SE：$name", NoSeFilter.isNoSeName(name))
        }
    }

    @Test
    fun `文件名里带标记也算（目录名干净时不能漏）`() {
        val t = track("01-noSE-與APP上的碰面.mp3", folder = "MP3")
        assertTrue(NoSeFilter.isNoSe(t))
    }

    @Test
    fun `目录名命中时整层音频都算`() {
        val t = track("01 序章.mp3", folder = "02_無SE/MP3")
        assertTrue(NoSeFilter.isNoSe(t))
    }

    // ---------------- ② 官方规则能反推出来的形态 ----------------

    @Test
    fun `cut 与 less 也是官方的否定词`() {
        assertTrue(NoSeFilter.isNoSeName("SEカット版"))
        assertTrue(NoSeFilter.isNoSeName("se-less"))
        assertTrue(NoSeFilter.isNoSeName("no cut SE"))
    }

    @Test
    fun `全角字母按半角算`() {
        assertTrue(NoSeFilter.isNoSeName("ＭＰ３＿ＮＯＳＥ"))
    }

    @Test
    fun `否定词与效果音词不要求相邻`() {
        assertTrue(NoSeFilter.isNoSeName("効果音抜き版（なしトラック）"))
        assertTrue(NoSeFilter.isNoSeName("無 修正 SE"))
    }

    // ---------------- ③ 反例 ----------------

    @Test
    fun `带效果音的版本不能被误判`() {
        val names = listOf(
            "SEあり",
            "SE付き",
            "効果音あり",
            "MP3",
            "WAV",
            "特典",
            "おまけ",
        )
        names.forEach { name ->
            assertFalse("不该判为无SE：$name", NoSeFilter.isNoSeName(name))
        }
    }

    @Test
    fun `只有 SE 没有否定词时不算`() {
        assertFalse(NoSeFilter.isNoSeName("SEX"))
        assertFalse(NoSeFilter.isNoSeName("01 sense of calm.mp3"))
    }

    @Test
    fun `非音频不参与判定`() {
        assertFalse(NoSeFilter.isNoSe(track("01-noSE.mp3.vtt", folder = "noSE", kind = TrackKind.SUBTITLE)))
        assertFalse(NoSeFilter.isNoSe(track("noSE.jpg", folder = "noSE", kind = TrackKind.IMAGE)))
        assertFalse(NoSeFilter.isNoSe(track("noSE.mp4", folder = "noSE", kind = TrackKind.VIDEO)))
    }

    @Test
    fun `空名字与根目录不命中`() {
        assertFalse(NoSeFilter.isNoSeName(""))
        assertFalse(NoSeFilter.isNoSeName("   "))
        // 顶层目录就是音频（folderPath 为空串）时只看文件名
        assertFalse(NoSeFilter.isNoSe(track("01.mp3")))
    }
}
