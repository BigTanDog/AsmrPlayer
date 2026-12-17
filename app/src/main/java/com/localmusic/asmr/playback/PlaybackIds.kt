package com.localmusic.asmr.playback

/**
 * 播放器 `mediaId` 的**构造与比对**（契约见 `decisions/009`：`asmr:{hash}` / `local:{docId}`）。
 *
 * **为什么单独拎出来**：这份契约以前在四个地方各写了一遍字面量
 * （`MediaItemFactory.remote`、`DetailViewModel` 两处、详情页高亮判定）。
 * 写多份的直接后果就是 R9 这个 bug——详情页拿"点播那一刻的 hash 副本"去比，
 * 而播放器切歌后没人回写，高亮永远停在当初点的那一首。
 * 现在**产生**（[remote] / [local]）与**比对**（[isCurrentRemote]）只走这里，改约定只需改一处。
 *
 * 纯 Kotlin、不碰 Android 类型：单测里可以直接跑，不需要 Robolectric。
 */
object PlaybackIds {

    /** 在线音轨的 mediaId 前缀，与进度主键**同一字符串**（`decisions/009` 第 1 条） */
    private const val REMOTE_PREFIX = "asmr:"

    /** 本地音轨的 mediaId 前缀；进度主键是另一套 `local:{rootKey}:{relPath}` */
    private const val LOCAL_PREFIX = "local:"

    /** 在线音轨的 mediaId：`asmr:{hash}`；`hash` 自带斜杠（`{workId}/{fileId}`），不做转义 */
    fun remote(hash: String): String = REMOTE_PREFIX + hash

    /** 本地音轨的 mediaId：`local:{docId}`；只用于播放器内部定位，不参与进度主键 */
    fun local(docId: String): String = LOCAL_PREFIX + docId

    /**
     * 播放器当前这条，是不是 [hash] 这一条在线音轨。
     *
     * [mediaId] **必须来自播放器**（`PlayerUiState.mediaId`），不能是 UI 自己记的副本——
     * UI 自建副本与播放器状态必然分叉（TDD §11.7）。
     * [hash] 为空表示这条连地址都拼不出来，永远不算"正在播"。
     */
    fun isCurrentRemote(mediaId: String?, hash: String?): Boolean =
        mediaId != null && hash != null && mediaId == remote(hash)

    /**
     * 从 mediaId 反解 hash（`asmr:{hash}` → `{hash}`）；非在线条目返回 null。
     *
     * 播放器里只剩 mediaId（重启后队列是从快照装回来的，没有 `FlatTrack`），
     * 需要它才能反查音轨树重新配字幕（R11）。
     */
    fun hashOf(mediaId: String?): String? =
        mediaId?.takeIf { it.startsWith(REMOTE_PREFIX) }
            ?.removePrefix(REMOTE_PREFIX)
            ?.takeIf { it.isNotBlank() }

    /**
     * hash 的第一段就是作品 id（`hash = "{workId}/{fileId}"`，TDD §5.2 实测）。
     *
     * 拿它去 `/api/tracks/{id}` 才能重新拿到字幕节点。第一段不是数字时返回 null，
     * 调用方按"这首没有字幕"处理——宁可没词，也不要拿猜出来的 id 去打接口。
     */
    fun workIdOf(hash: String?): Long? = hash?.substringBefore('/')?.toLongOrNull()

    /**
     * 从播放器的 mediaId 反解作品 id（R20：播放页点标题跳详情）。
     *
     * 本地条目（`local:`）没有作品详情页，返回 null；`asmr:` 但第一段不是数字也返回 null，
     * 调用方按"这条没有详情"处理——宁可点不动，也不要拿猜出来的 id 去打接口。
     */
    fun workIdOfMedia(mediaId: String?): Long? = workIdOf(hashOf(mediaId))
}
