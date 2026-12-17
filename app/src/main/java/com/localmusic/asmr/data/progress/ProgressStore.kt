package com.localmusic.asmr.data.progress

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val Context.progressDataStore by preferencesDataStore(name = "progress")

/**
 * 播放进度存储（PRD §6.4 / TDD §5.4）。
 *
 * 三个必须做对的点：
 * 1. **Mutex 串行化，且整段在 IO 上**：15 秒 ticker 与"暂停/切歌/拖动"天然并发，都是读改写，
 *    不加锁会丢更新。锁必须在 IO 上拿：服务销毁时 `onDestroy` 会 `runBlocking` 等这把锁，
 *    如果锁在 Main 上拿，前一次写入释放锁要回 Main 恢复，两边互等就是 ANR。
 * 2. **一条记录一个 key**：早期版本把整个列表塞进同一个字符串，每 15 秒全量 parse + 全量重写；
 *    到 2000 条时每次约 250KB，一小时要写几十 MB。现在高频路径只碰一条记录。
 * 3. **上限 2000 条**：一个作品常有 20–40 轨，500 条只够十几个作品。
 */
class ProgressStore(private val context: Context) {

    private val mutex = Mutex()
    private var writesSinceTrim = 0

    suspend fun get(mediaId: String): ProgressRecord? = withContext(Dispatchers.IO) {
        context.progressDataStore.data.first()[keyOf(mediaId)]?.let(::decode)
    }

    suspend fun save(record: ProgressRecord) = withContext(Dispatchers.IO) {
        mutex.withLock {
            context.progressDataStore.edit { prefs ->
                prefs[keyOf(record.mediaId)] = encode(record)
            }
            if (++writesSinceTrim >= TRIM_EVERY_WRITES) {
                writesSinceTrim = 0
                trimLocked()
            }
        }
    }

    /**
     * 淘汰最旧的，只在攒够 [TRIM_EVERY_WRITES] 次写入后做一次，避免每次都全表扫。
     *
     * 选择哪些记录被淘汰由 [ProgressTrim] 决定（纯函数、有单测）；
     * 这里只负责"把 mediaId 映射回 DataStore key"和清理解不开的脏记录。
     * 调用方已持有 [mutex] 且在 IO 上，所以这里不再切调度器。
     */
    private suspend fun trimLocked() {
        context.progressDataStore.edit { prefs ->
            val keys = ourKeys(prefs)
            if (keys.size <= ProgressTrim.MAX_RECORDS) return@edit

            val keyByMediaId = HashMap<String, Preferences.Key<String>>(keys.size)
            val records = ArrayList<ProgressRecord>(keys.size)
            keys.forEach { key ->
                val record = prefs[key]?.let(::decode)
                if (record == null) {
                    // 解不开的记录留着只会占配额，永远也不会被读到
                    prefs.remove(key)
                } else {
                    keyByMediaId[record.mediaId] = key
                    records += record
                }
            }
            ProgressTrim.evict(records).forEach { mediaId ->
                keyByMediaId[mediaId]?.let { prefs.remove(it) }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun ourKeys(prefs: Preferences): List<Preferences.Key<String>> =
        prefs.asMap().keys
            .filter { it.name.startsWith(KEY_PREFIX) }
            .map { it as Preferences.Key<String> }

    private fun keyOf(mediaId: String) = stringPreferencesKey(KEY_PREFIX + mediaId)

    private fun encode(record: ProgressRecord): String = JSONObject().apply {
        put("mediaId", record.mediaId)
        put("positionMs", record.positionMs)
        put("durationMs", record.durationMs)
        put("updatedAt", record.updatedAt)
        put("title", record.title)
    }.toString()

    private fun decode(raw: String): ProgressRecord? = runCatching {
        val obj = JSONObject(raw)
        ProgressRecord(
            mediaId = obj.getString("mediaId"),
            positionMs = obj.optLong("positionMs"),
            durationMs = obj.optLong("durationMs"),
            updatedAt = obj.optLong("updatedAt"),
            title = obj.optString("title"),
        )
    }.getOrNull()

    private companion object {
        const val KEY_PREFIX = "p:"

        /** 攒够这么多次写入才扫一次全表；上限本身在 `ProgressTrim` */
        const val TRIM_EVERY_WRITES = 100
    }
}
