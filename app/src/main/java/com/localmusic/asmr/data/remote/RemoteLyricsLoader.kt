package com.localmusic.asmr.data.remote

import com.localmusic.asmr.core.lyric.LyricParser
import com.localmusic.asmr.core.lyric.LyricsCache
import com.localmusic.asmr.playback.PlaybackIds
import java.util.concurrent.ConcurrentHashMap

/**
 * 在线音轨的歌词装载（R11）。
 *
 * 形状是「一组音轨 → 每条配字幕 → 抓正文 → 解析 → 写进 [LyricsCache]」，
 * 两个入口共用这一份实现：
 *
 * - **详情页点播**：音轨树已经在手上（`DetailUiState.tracks`），走 [knownTracks] 参数直传，不重复打接口；
 * - **重启后恢复的队列**：播放器里只剩 `asmr:{workId}/{fileId}`，用 [PlaybackIds.workIdOf] 反解
 *   workId 再拉一次 `/api/tracks/{id}`（会话内按 workId 缓存，自动切歌只拉一次）。
 *
 * 为什么不在 `DetailViewModel` 里做：字幕装载**不能跟着页面生死**。
 * 用户播完就退出详情页、或者干脆杀进程重进，词还得在（用户 2026-11-06 反馈的场景）。
 *
 * 刻意不依赖 `android.util.Log`：这个类要能在 JVM 单测里直接跑（无 Robolectric）。
 */
class RemoteLyricsLoader(
    private val resolver: StreamUrlResolver,
    private val lyrics: LyricsCache,
    /** 抓字幕正文（`SubtitleFetcher::fetch`）；失败返回 null */
    private val fetchSubtitle: suspend (url: String) -> String?,
    /** 拉某作品拍平后的音轨树；失败返回 null */
    private val fetchTracks: suspend (workId: Long) -> List<FlatTrack>?,
) {

    /**
     * workId → 音轨树。只缓存成功的结果：网络抖动拿到的空树下次还要能重试。
     *
     * 用 `ConcurrentHashMap` 而不是 `Mutex + HashMap`，是为了让 [remember] **不是挂起函数**：
     * 详情页点播那一瞬是「`playback.play()` → 播放器事件 → 播放器侧装载」与
     * 「详情页整层预取」两条路同时触发，如果缓存写入要挂起，两边就会各拉一次 `/api/tracks`
     * （实测过一次：真机日志里同作品出现两份 `字幕补齐`，条数相加正好等于队列条数）。
     */
    private val tracksByWork = ConcurrentHashMap<Long, List<FlatTrack>>()

    /** 正在抓的 mediaId，防止同一条被两条路径同时抓一遍 */
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    /** 同步记住音轨树：调用方手上已经有一份时先写进来，另一条路径就不用再请求接口 */
    fun remember(workId: Long, tracks: List<FlatTrack>) {
        if (workId > 0L && tracks.isNotEmpty()) tracksByWork[workId] = tracks
    }

    /**
     * 把 [hashes] 这些在线音轨的字幕补进缓存。
     *
     * @param knownTracks 调用方手上已有的音轨树（详情页）。给了就不再请求 `/api/tracks`。
     * @return 本次**真正抓到**歌词的条数（没有字幕、缓存已有、拉取失败都不计入）。
     */
    suspend fun load(
        workId: Long,
        hashes: Collection<String>,
        knownTracks: List<FlatTrack>? = null,
    ): Int {
        if (workId <= 0L || hashes.isEmpty()) return 0
        // 全都已经在缓存里就一次请求都不发：详情页刚预取完、播放器这边又收到一次
        // 「当前曲目变了」是常态（两条路径都会触发），没必要为此再拉一遍音轨树
        if (hashes.all { lyrics.lines.value.containsKey(PlaybackIds.remote(it)) }) return 0
        if (knownTracks != null) remember(workId, knownTracks)
        val tracks = knownTracks?.takeIf { it.isNotEmpty() } ?: tracksOf(workId) ?: return 0

        var loaded = 0
        hashes.forEach { hash -> if (loadOne(tracks, hash)) loaded++ }
        return loaded
    }

    /**
     * 单条：[已缓存 / 在途] → 跳过；找不到对应音频（不是这个作品的）→ 跳过；
     * 没有字幕 → 写空表占位（否则上一首的词会"粘"在这一首上）。
     */
    private suspend fun loadOne(tracks: List<FlatTrack>, hash: String): Boolean {
        val mediaId = PlaybackIds.remote(hash)
        if (lyrics.lines.value.containsKey(mediaId)) return false
        val audio = tracks.firstOrNull { it.kind == TrackKind.AUDIO && it.hash == hash } ?: return false
        if (!begin(mediaId)) return false

        try {
            val subtitle = LyricResolver.resolve(audio, tracks)
            val url = subtitle?.let { resolver.candidates(it).firstOrNull() }
            if (subtitle == null || url == null) {
                lyrics.putEmpty(mediaId)
                return false
            }
            val text = fetchSubtitle(url)
            if (text.isNullOrBlank()) {
                lyrics.putEmpty(mediaId)
                return false
            }
            val parsed = LyricParser.parse(subtitle.title, text)
            // 解析失败也是"没有歌词"，但不能把空表当成功，否则调用方会以为取到了
            if (parsed.isEmpty()) {
                lyrics.putEmpty(mediaId)
                return false
            }
            lyrics.put(mediaId, parsed)
            return true
        } finally {
            end(mediaId)
        }
    }

    /**
     * 音轨树按 workId 缓存。
     *
     * [fetchTracks] 抛异常时**不在这里吞**：调用方（ViewModels / `PlaybackConnection`）
     * 才有日志上下文，让它在那边落一条 warn 比这里静默失败好查（`AGENTS.md §6` 禁吞异常）。
     */
    private suspend fun tracksOf(workId: Long): List<FlatTrack>? {
        tracksByWork[workId]?.let { return it }
        val fetched = fetchTracks(workId)
        if (fetched.isNullOrEmpty()) return null
        remember(workId, fetched)
        return fetched
    }

    /** @return true = 这次由我负责抓；false = 已经有人抓过 / 正在抓（`newKeySet().add` 是原子的） */
    private fun begin(mediaId: String): Boolean = inFlight.add(mediaId)

    private fun end(mediaId: String) {
        inFlight -= mediaId
    }
}
