package com.localmusic.asmr.data.settings

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** 已授权的音乐库根目录 */
data class RootDir(val uri: Uri, val name: String)

class SettingsStore(private val context: Context) {

    private object Keys {
        val ROOT_URI = stringPreferencesKey("saf_root_uri")
        val ROOT_NAME = stringPreferencesKey("saf_root_name")
        val ROOT_URI_SD = stringPreferencesKey("saf_root_uri_sd")
        val ROOT_NAME_SD = stringPreferencesKey("saf_root_name_sd")
        val ACTIVE_LOCAL_ROOT = stringPreferencesKey("saf_active_root")
        val REPEAT_MODE = intPreferencesKey("playback_repeat_mode")
        val STOP_ON_TASK_REMOVED = booleanPreferencesKey("stop_on_task_removed")
        val MIRROR_OVERRIDE = stringPreferencesKey("mirror_override")
        /** R23：第一次输入并校验通过的线路，绑定为「默认线路」 */
        val MIRROR_DEFAULT = stringPreferencesKey("mirror_default")
        val PREFER_CHINESE_LYRIC = booleanPreferencesKey("prefer_chinese_lyric")
        val KEEPALIVE_SHOWN_AT = longPreferencesKey("keepalive_guide_shown_at")
        val HIDE_NO_SE = booleanPreferencesKey("hide_no_se")

        /** 官方推荐接口要的客户端标识（R21）。本机随机生成，不关联账号、不上报任何行为 */
        val RECOMMENDER_UUID = stringPreferencesKey("recommender_uuid")

        // ---- 账号（P3 / S8）：TDD §12 的三个键 + 收藏页选项 ----
        val AUTH_TOKEN_ENC = stringPreferencesKey("auth_token_enc")
        val AUTH_USER_NAME = stringPreferencesKey("auth_user_name")
        val AUTH_EXPIRES_HINT = longPreferencesKey("auth_expires_hint")
        val COLLECTION_LIST = stringPreferencesKey("collection_list")
    }

    val root: Flow<RootDir?> = rootOf(Keys.ROOT_URI, Keys.ROOT_NAME)

    /** SD 卡的第二个授权根（PRD FR-L2：上限 2 个，不提供第三个） */
    val sdRoot: Flow<RootDir?> = rootOf(Keys.ROOT_URI_SD, Keys.ROOT_NAME_SD)

    /** 本地页当前读取哪个根；默认内部存储（PRD FR-L2 / §4.7） */
    val activeLocalRoot: Flow<String> = context.settingsDataStore.data.map { prefs ->
        normalizeLocalRoot(prefs[Keys.ACTIVE_LOCAL_ROOT])
    }

    suspend fun setActiveLocalRoot(key: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_LOCAL_ROOT] = normalizeLocalRoot(key)
        }
    }

    private fun rootOf(uriKey: Preferences.Key<String>, nameKey: Preferences.Key<String>): Flow<RootDir?> =
        context.settingsDataStore.data.map { prefs ->
            val raw = prefs[uriKey] ?: return@map null
            val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return@map null
            RootDir(uri = uri, name = prefs[nameKey].orEmpty())
        }

    /** 播放模式：存 ExoPlayer 的 `REPEAT_MODE_*` 原值，默认 0（顺序播放） */
    val repeatMode: Flow<Int> = context.settingsDataStore.data.map { it[Keys.REPEAT_MODE] ?: 0 }

    suspend fun setRepeatMode(mode: Int) {
        context.settingsDataStore.edit { it[Keys.REPEAT_MODE] = mode }
    }

    /** 当前线路（域名或完整 URL）；null = 未配置。PRD FR-O8 / R23 */
    val mirrorOverride: Flow<String?> = context.settingsDataStore.data.map { it[Keys.MIRROR_OVERRIDE] }

    /** 第一次输入并保存的默认线路；null = 还没填写过（弹窗里「恢复默认线路」隐藏） */
    val mirrorDefault: Flow<String?> = context.settingsDataStore.data.map { it[Keys.MIRROR_DEFAULT] }

    suspend fun setMirrorOverride(domain: String?) {
        context.settingsDataStore.edit { prefs ->
            val value = domain?.trim()?.takeIf { it.isNotEmpty() }
            if (value == null) {
                prefs.remove(Keys.MIRROR_OVERRIDE)
            } else {
                prefs[Keys.MIRROR_OVERRIDE] = value
            }
        }
    }

    /**
     * 保存当前线路（R23）：**第一次**保存时同时把这条线路绑定为默认线路，
     * 之后只改当前线路、不覆盖默认线路。原子写在一个 edit 里，避免两次写之间被杀导致默认线路丢失。
     */
    suspend fun saveMirrorLine(line: String) {
        context.settingsDataStore.edit { prefs ->
            val value = line.trim()
            if (prefs[Keys.MIRROR_DEFAULT].isNullOrBlank()) {
                prefs[Keys.MIRROR_DEFAULT] = value
            }
            prefs[Keys.MIRROR_OVERRIDE] = value
        }
    }

    /** 旧版本升级迁移：已有当前线路但还没有默认线路时补登记，已有默认线路不覆盖 */
    suspend fun ensureMirrorDefault(line: String) {
        context.settingsDataStore.edit { prefs ->
            val value = line.trim()
            if (value.isNotEmpty() && prefs[Keys.MIRROR_DEFAULT].isNullOrBlank()) {
                prefs[Keys.MIRROR_DEFAULT] = value
            }
        }
    }

    /** 「恢复默认线路」：把当前线路改回第一次绑定的默认线路；没有默认线路时什么都不做 */
    suspend fun restoreDefaultMirrorLine() {
        val default = context.settingsDataStore.data.map { it[Keys.MIRROR_DEFAULT] }.first()?.trim()
        if (!default.isNullOrEmpty()) setMirrorOverride(default)
    }

    /** 从最近任务划掉时是否停止播放，默认开（PRD FR-P9） */
    val stopOnTaskRemoved: Flow<Boolean> =
        context.settingsDataStore.data.map { it[Keys.STOP_ON_TASK_REMOVED] ?: true }

    suspend fun setStopOnTaskRemoved(stop: Boolean) {
        context.settingsDataStore.edit { it[Keys.STOP_ON_TASK_REMOVED] = stop }
    }

    suspend fun setRoot(uri: Uri, displayName: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ROOT_URI] = uri.toString()
            prefs[Keys.ROOT_NAME] = displayName
        }
    }

    suspend fun clearRoot() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.ROOT_URI)
            prefs.remove(Keys.ROOT_NAME)
        }
    }

    suspend fun setSdRoot(uri: Uri, displayName: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ROOT_URI_SD] = uri.toString()
            prefs[Keys.ROOT_NAME_SD] = displayName
        }
    }

    suspend fun clearSdRoot() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.ROOT_URI_SD)
            prefs.remove(Keys.ROOT_NAME_SD)
        }
    }

    /** 多语言字幕并存时优先中文（PRD FR-Y6），默认开 */
    val preferChineseLyric: Flow<Boolean> =
        context.settingsDataStore.data.map { it[Keys.PREFER_CHINESE_LYRIC] ?: true }

    suspend fun setPreferChineseLyric(prefer: Boolean) {
        context.settingsDataStore.edit { it[Keys.PREFER_CHINESE_LYRIC] = prefer }
    }

    /**
     * 详情页是否隐藏无效果音（无SE）的音频，**默认关**（R19 / `decisions/045`）。
     *
     * 关着时只在行尾挂一枚红「无SE」标签；打开后这些音频不再出现在详情页，
     * 播放队列与下载清单也跟着少（见 `DetailUiState.shownTracks`）。
     */
    val hideNoSe: Flow<Boolean> =
        context.settingsDataStore.data.map { it[Keys.HIDE_NO_SE] ?: false }

    suspend fun setHideNoSe(hide: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIDE_NO_SE] = hide }
    }

    /**
     * 「为你推荐」接口要的 `recommenderUuid`（R21）：第一次用就生成一个随机 UUID 落盘，之后一直用它。
     *
     * 这是**本机随机数**，不含任何设备信息，也不随账号走；本项目也不往 `/api/recommender/feedback`
     * 发行为埋点（PRD §7 不收集数据），所以服务端拿到的只是"同一个客户端又来了"。
     */
    suspend fun recommenderUuid(): String {
        val saved = context.settingsDataStore.data.map { it[Keys.RECOMMENDER_UUID] }.first()
        if (!saved.isNullOrBlank()) return saved
        val created = UUID.randomUUID().toString()
        context.settingsDataStore.edit { it[Keys.RECOMMENDER_UUID] = created }
        return created
    }

    /** 上次主动弹保活引导的时间；PRD §5.5 要求 7 天内不再弹 */
    val keepaliveShownAt: Flow<Long> =
        context.settingsDataStore.data.map { it[Keys.KEEPALIVE_SHOWN_AT] ?: 0L }

    suspend fun markKeepaliveShown(at: Long = System.currentTimeMillis()) {
        context.settingsDataStore.edit { it[Keys.KEEPALIVE_SHOWN_AT] = at }
    }

    // ---------------- 账号（P3 / S8） ----------------
    //
    // 这一层只管"原样落盘"：拿到手的 `auth_token_enc` 已经是密文，
    // 加密与解密失败的降级全在 `data/auth`，这里不解析、也不该知道它是什么。

    /** Keystore 加密后的 token。**明文永不落盘**（TDD §6.9.3） */
    val authTokenEnc: Flow<String?> =
        context.settingsDataStore.data.map { it[Keys.AUTH_TOKEN_ENC] }

    /** 登录用户名：明文，只用于界面显示「已登录为 xxx」 */
    val authUserName: Flow<String?> =
        context.settingsDataStore.data.map { it[Keys.AUTH_USER_NAME] }

    /** 上次判定登录失效的时间；0 表示从未失效 */
    val authExpiresHint: Flow<Long> =
        context.settingsDataStore.data.map { it[Keys.AUTH_EXPIRES_HINT] ?: 0L }

    suspend fun setAuthToken(enc: String) {
        context.settingsDataStore.edit { it[Keys.AUTH_TOKEN_ENC] = enc }
    }

    suspend fun setAuthUserName(name: String?) {
        val value = name?.trim()?.takeIf { it.isNotEmpty() }
        context.settingsDataStore.edit { prefs ->
            if (value == null) prefs.remove(Keys.AUTH_USER_NAME) else prefs[Keys.AUTH_USER_NAME] = value
        }
    }

    suspend fun setAuthExpiresHint(at: Long) {
        context.settingsDataStore.edit { it[Keys.AUTH_EXPIRES_HINT] = at }
    }

    /** 只清 token（失效降级用）：用户名留着，好显示「登录已失效 · xxx」 */
    suspend fun clearAuthToken() {
        context.settingsDataStore.edit { it.remove(Keys.AUTH_TOKEN_ENC) }
    }

    /** 退出登录：三个键一起清，回到"从没登录过" */
    suspend fun clearAuth() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(Keys.AUTH_TOKEN_ENC)
            prefs.remove(Keys.AUTH_USER_NAME)
            prefs.remove(Keys.AUTH_EXPIRES_HINT)
        }
    }

    /**
     * 收藏页显示哪一类（PRD FR-A4；2026-11-01 由"两 tab"改为"单列表 + 本选项"）。
     * 存字符串而不是枚举：DataStore 只认基本类型，映射放读取处。
     */
    val collectionList: Flow<String> =
        context.settingsDataStore.data.map { it[Keys.COLLECTION_LIST] ?: COLLECTION_PROGRESS }

    suspend fun setCollectionList(value: String) {
        context.settingsDataStore.edit { it[Keys.COLLECTION_LIST] = value }
    }

    companion object {
        /** 默认「我的进度」（PRD v1.9） */
        const val COLLECTION_PROGRESS = "progress"
        const val COLLECTION_REVIEWED = "reviewed"

        /** 本地页读取的授权根；与 `LocalViewModel` 的 ROOT_* 同源 */
        const val LOCAL_ROOT_INTERNAL = "internal"
        const val LOCAL_ROOT_SD = "sd"

        /** 未知/损坏的值一律归到内部存储；本地页只认两个根 */
        fun normalizeLocalRoot(key: String?): String =
            if (key == LOCAL_ROOT_SD) LOCAL_ROOT_SD else LOCAL_ROOT_INTERNAL
    }
}
