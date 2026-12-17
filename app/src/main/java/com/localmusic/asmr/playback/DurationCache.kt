package com.localmusic.asmr.playback

/**
 * 每首曲目最近一次的已知时长（S5 修复轮 #2）。
 *
 * 为什么需要这个：自动切歌时 `player.currentMediaItem` 已经是**新**曲，
 * `player.duration` 读出来是新曲长度。旧曲的进度记录如果跟着写这个值，
 * `ResumeRules.shouldSuggest` 里的 `duration - position >= 10s` 就会算错——
 * 长音轨听完了被记成"没听完"，或者反过来。
 * `Player.PositionInfo` 只带位置不带时长，所以只能自己缓存。
 *
 * 只存 `key -> Long`，LRU 上限 200 条，纯内存，不碰磁盘。
 */
class DurationCache(private val maxEntries: Int = 200) {

    private val entries = object : LinkedHashMap<String, Long>(16, 0.75f, true) {}

    /** 非正值（`C.TIME_UNSET` 等）一律不记，避免把"不知道"写成 0 秒 */
    fun remember(key: String, durationMs: Long) {
        if (durationMs <= 0L) return
        entries[key] = durationMs
        while (entries.size > maxEntries) {
            val eldest = entries.keys.firstOrNull() ?: break
            entries.remove(eldest)
        }
    }

    fun get(key: String): Long? = entries[key]

    fun clear() = entries.clear()
}
