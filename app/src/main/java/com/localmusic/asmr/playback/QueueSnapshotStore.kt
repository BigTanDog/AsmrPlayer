package com.localmusic.asmr.playback

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * 队列里的一条，只存**重建 MediaItem 需要的东西**。
 *
 * [candidates] 是这条音轨的候选地址（在线音频的签名地址会过期，
 * 光存第一级到第二天就打不开了）：恢复出来的队列仍然能逐级降级。
 */
data class SnapshotItem(
    val mediaId: String = "",
    val uri: String = "",
    val title: String = "",
    val artist: String = "",
    val artworkUri: String? = null,
    val progressKey: String? = null,
    val relPath: String? = null,
    // 时长：恢复出来的条目没 prepare 过，播放器不知道自己有多长，
    // 迷你条会显示「0:11 / 0:00」，所以时长也得落盘（R4 真机）
    val durationMs: Long = 0L,
    val candidates: List<String> = emptyList(),
    /**
     * 所属作品 id（仅在线条目）。
     *
     * 重启后没有 `FlatTrack`，只能靠它去 `/api/tracks/{id}` 把字幕配回来（R11）。
     * 老版本落的快照没有这个字段，读出来是 0 —— 播放器会退回从 hash 反解。
     */
    val workId: Long = 0L,
)

/** 上次的队列 + 播到第几条 + 播到哪一秒 */
data class QueueSnapshot(
    val items: List<SnapshotItem> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0L,
)

/**
 * 要不要拿快照去填播放器（R4 反馈 #5）。
 *
 * 抽成纯函数是为了能单测：这条规则错了会导致两种事故——
 * 队列明明还在却被快照覆盖（正在听的东西被换掉），
 * 或者服务已经死了却不恢复（重开 App 底部没有迷你条）。
 */
internal fun shouldRestore(existingCount: Int, snapshot: QueueSnapshot?): Boolean =
    existingCount <= 0 && !snapshot?.items.isNullOrEmpty()

/** 快照里的下标越界（上次的队列被删过、或者只剩一条）时夹回合法范围 */
internal fun restoreIndex(index: Int, size: Int): Int =
    if (size <= 0) 0 else index.coerceIn(0, size - 1)

/**
 * 手写序列化，**不走 Gson 的反射**。
 *
 * 踩过的坑（R4 装机即崩）：`gson.fromJson(json, QueueSnapshot::class.java)` 看起来没问题，
 * 单测也过，但 release 包被 R8 处理后字段的泛型签名（`List<SnapshotItem>`）没了，
 * Gson 只能按 `List<Object>` 反序列化 → 每个元素变成 `LinkedTreeMap`，
 * 在 `item.mediaId` 那一行直接 `ClassCastException: LinkedTreeMap cannot be cast to SnapshotItem`。
 * 单元测试跑的是未混淆的 JVM 字节码，永远抓不到这个，所以这里干脆自己写死键名和类型。
 */
internal fun snapshotToJson(snapshot: QueueSnapshot): String {
    val items = JsonArray()
    snapshot.items.forEach { item ->
        val obj = JsonObject()
        obj.addProperty("mediaId", item.mediaId)
        obj.addProperty("uri", item.uri)
        obj.addProperty("title", item.title)
        obj.addProperty("artist", item.artist)
        obj.addProperty("artworkUri", item.artworkUri)
        obj.addProperty("progressKey", item.progressKey)
        obj.addProperty("relPath", item.relPath)
        obj.addProperty("durationMs", item.durationMs)
        obj.addProperty("workId", item.workId)
        val candidates = JsonArray()
        item.candidates.forEach { candidates.add(it) }
        obj.add("candidates", candidates)
        items.add(obj)
    }
    val root = JsonObject()
    root.add("items", items)
    root.addProperty("index", snapshot.index)
    root.addProperty("positionMs", snapshot.positionMs)
    return root.toString()
}

/** 与 [snapshotToJson] 成对；坏数据（被手动改过、旧版本残留）一律当没有 */
internal fun snapshotFromJson(json: String?): QueueSnapshot? {
    if (json.isNullOrBlank()) return null
    return runCatching {
        val root = JsonParser.parseString(json).asJsonObject
        val items = root.getAsJsonArray("items")?.mapNotNull { element ->
            runCatching {
                val obj = element.asJsonObject
                SnapshotItem(
                    mediaId = obj.stringOrEmpty("mediaId"),
                    uri = obj.stringOrEmpty("uri"),
                    title = obj.stringOrEmpty("title"),
                    artist = obj.stringOrEmpty("artist"),
                    artworkUri = obj.stringOrNull("artworkUri"),
                    progressKey = obj.stringOrNull("progressKey"),
                    relPath = obj.stringOrNull("relPath"),
                    durationMs = obj.longOrZero("durationMs"),
                    workId = obj.longOrZero("workId"),
                    // 数组元素是 JsonPrimitive，直接按字符串取；坏元素就跳过
                    candidates = obj.getAsJsonArray("candidates")
                        ?.mapNotNull { element2 ->
                            runCatching { element2.asString }.getOrNull()
                        }
                        .orEmpty(),
                )
            }.getOrNull()
        }.orEmpty()
        QueueSnapshot(
            items = items,
            index = root.intOrZero("index"),
            positionMs = root.longOrZero("positionMs"),
        )
    }.getOrNull()
}

private fun JsonObject.stringOrNull(name: String): String? =
    get(name)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asString }.getOrNull() }

private fun JsonObject.stringOrEmpty(name: String): String = stringOrNull(name).orEmpty()

private fun JsonObject.intOrZero(name: String): Int =
    get(name)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asInt }.getOrNull() } ?: 0

private fun JsonObject.longOrZero(name: String): Long =
    get(name)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asLong }.getOrNull() } ?: 0L

/**
 * 队列快照的落盘（R4 反馈 #5）。
 *
 * 用 SharedPreferences 而不是 DataStore：这里要的是「随时能同步读一次」，
 * 而且写入频率是秒钟级（播到哪一秒），DataStore 的挂起读写反而更绕。
 * 快照最多几十条，序列化开销可以忽略。
 */
class QueueSnapshotStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun save(snapshot: QueueSnapshot) {
        prefs.edit().putString(KEY, snapshotToJson(snapshot)).apply()
    }

    fun load(): QueueSnapshot? = snapshotFromJson(prefs.getString(KEY, null))

    /** 队列被用户清空时才调：留着快照会让下次启动"复活"已经删掉的歌 */
    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private companion object {
        const val FILE = "queue_snapshot"
        const val KEY = "snapshot"
    }
}
