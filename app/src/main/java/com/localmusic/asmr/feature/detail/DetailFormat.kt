package com.localmusic.asmr.feature.detail

import com.localmusic.asmr.data.remote.FlatTrack
import com.localmusic.asmr.data.remote.TrackKind

/**
 * 详情页的一组内容：一颗 chip + 它下面的列表。
 *
 * PRD FR-D5：**按接口实际内容生成，有才显示**——注意这里不再只有「音轨/字幕/图片」三颗写死的，
 * mp3 与 wav 必须分开（用户 R3 反馈 #3）：同一作品常常同时提供 mp3 与 wav 两套，
 * 挤在一颗「音轨 n」里，用户没法按格式挑。
 */
enum class DetailGroup { MP3, WAV, OTHER_AUDIO, VIDEO, SUBTITLE, IMAGE }

object DetailFormat {

    /**
     * 显示顺序 = PRD §6.1 的格式优先级：
     * `MP3 → WAV → 其他音频（flac/m4a 等） → MP4 → 字幕 → 图片`。
     */
    private val ORDER = listOf(
        DetailGroup.MP3,
        DetailGroup.WAV,
        DetailGroup.OTHER_AUDIO,
        DetailGroup.VIDEO,
        DetailGroup.SUBTITLE,
        DetailGroup.IMAGE,
    )

    fun extOf(title: String): String = title.substringAfterLast('.', "").lowercase()

    /**
     * 一条拍平后的音轨属于哪一组。
     *
     * **按扩展名分，不按目录分**：mp3/ 与 wav/ 分开放的作品要分开，
     * 同一目录里混放 mp3 与 wav 的作品也要分开，只有扩展名同时满足这两种（`decisions/018`）。
     * `.txt` 台本、pdf 这些 `TrackKind.OTHER` 不在详情页展示，返回 null。
     */
    fun groupOf(track: FlatTrack): DetailGroup? = when (track.kind) {
        TrackKind.AUDIO -> when (extOf(track.title)) {
            "mp3" -> DetailGroup.MP3
            "wav" -> DetailGroup.WAV
            else -> DetailGroup.OTHER_AUDIO
        }

        TrackKind.VIDEO -> DetailGroup.VIDEO
        TrackKind.SUBTITLE -> DetailGroup.SUBTITLE
        TrackKind.IMAGE -> DetailGroup.IMAGE
        else -> null
    }

    /** 这个作品实际要显示哪几组，已按 §6.1 排好序 */
    fun groups(tracks: List<FlatTrack>): List<DetailGroup> =
        ORDER.filter { group -> tracks.any { groupOf(it) == group } }

    fun tracksOf(tracks: List<FlatTrack>, group: DetailGroup): List<FlatTrack> =
        tracks.filter { groupOf(it) == group }

    /**
     * 默认选中哪一组：§6.1 里优先级最高的那个。
     * **只有 MP4 时也要选中 MP4**（此时所有行不可播，仅展示与下载）。
     */
    fun defaultGroup(tracks: List<FlatTrack>): DetailGroup? = groups(tracks).firstOrNull()

    /** MP4「仅展示与下载，不播放」（PRD §6.1 末句） */
    fun isPlayableGroup(group: DetailGroup): Boolean = group != DetailGroup.VIDEO && group != DetailGroup.IMAGE

    /**
     * 能下载的组：四个"音/视频"组。
     *
     * **不能拿 [isPlayableGroup] 顶替**：它排除 VIDEO，而 MP4 恰恰是"可下载不可播"。
     * 两个集合的语义不同，只是恰好有三个成员重合。
     */
    private val DOWNLOADABLE = listOf(
        DetailGroup.MP3,
        DetailGroup.WAV,
        DetailGroup.OTHER_AUDIO,
        DetailGroup.VIDEO,
    )

    fun downloadableGroups(tracks: List<FlatTrack>): List<DetailGroup> =
        groups(tracks).filter { it in DOWNLOADABLE }
}

/**
 * 组的 chip 文案。
 *
 * 从 `DetailScreen` 的 private 函数提上来的：下载面板也要显示同一批 chip，
 * 复制一份迟早在两处漂成"MP3 16"与"MP3 15"。
 */
@androidx.annotation.StringRes
fun groupLabelRes(group: DetailGroup): Int = when (group) {
    DetailGroup.MP3 -> com.localmusic.asmr.R.string.detail_chip_mp3
    DetailGroup.WAV -> com.localmusic.asmr.R.string.detail_chip_wav
    DetailGroup.OTHER_AUDIO -> com.localmusic.asmr.R.string.detail_chip_other_audio
    DetailGroup.VIDEO -> com.localmusic.asmr.R.string.detail_chip_mp4
    DetailGroup.SUBTITLE -> com.localmusic.asmr.R.string.detail_chip_subtitle
    DetailGroup.IMAGE -> com.localmusic.asmr.R.string.detail_chip_image
}
