package com.localmusic.asmr.core.lyric

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 当前这一首的歌词（内存缓存一份，单文件几十 KB）。
 *
 * 只存"当前"，不做 LRU：歌词只在播放页显示，切歌时重新取一次即可，
 * 为它维护一个多级缓存是过度设计。
 */
class LyricsCache {

    private val _lines = MutableStateFlow<Map<String, List<LyricLine>>>(emptyMap())

    /** mediaId -> 歌词；查不到就是"没有字幕" */
    val lines: StateFlow<Map<String, List<LyricLine>>> = _lines.asStateFlow()

    fun put(mediaId: String, lines: List<LyricLine>) {
        _lines.update { current ->
            // 本地整层入队时一次要放十几条，留个上界防止无限增长
            val next = current + (mediaId to lines)
            if (next.size <= MAX_ENTRIES) next else next.entries.drop(next.size - MAX_ENTRIES).associate { it.toPair() }
        }
    }

    /** 没有字幕时也要占位（空表），否则上一首的词会"粘"在新歌上 */
    fun putEmpty(mediaId: String) = put(mediaId, emptyList())

    fun linesFor(mediaId: String?): List<LyricLine> =
        mediaId?.let { _lines.value[it] }.orEmpty()

    private companion object {
        const val MAX_ENTRIES = 200
    }
}
