package com.localmusic.asmr.data.remote

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import kotlin.math.min

/**
 * 镜像选择（TDD §6.4）。
 *
 * 关键点：**`order()` 必须把 `mirrors` 的原始下标一起返回**。
 * 早期示意代码用 `withIndex()` 的循环序号回调 `onSuccess/onFailure`，
 * 而 `order()` 返回的是重排后的列表，序号与下标没有对应关系——
 * 冷却会记到无辜的镜像上，`preferred` 也会指错线路。
 *
 * [clock] 可注入，便于单测控制冷却时间。
 */
class MirrorRouter(
    private val mirrors: List<HttpUrl>,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) {

    private val lock = Any()
    private var preferred = 0
    private val failCount = IntArray(mirrors.size)
    private val cooldownUntil = LongArray(mirrors.size)

    /**
     * 用户填写的线路：永远排第一且不参与冷却。
     * R23 起内置列表为空（不提供任何具体线路），所以未配置时 `order()` 为空。
     */
    @Volatile
    var override: HttpUrl? = null

    private val _currentHost = MutableStateFlow("")

    /** 当前实际会打到的域名。线路行要跟着 failover 变，不能只在设置变更时刷新 */
    val currentHost: StateFlow<String> = _currentHost.asStateFlow()

    fun refreshCurrentHost() {
        _currentHost.value = override?.host ?: order().firstOrNull()?.url?.host.orEmpty()
    }

    fun order(): List<MirrorEntry> = synchronized(lock) {
        val manual = override
        if (manual != null) {
            val knownIndex = mirrors.indexOf(manual)
            val rest = mirrors.indices
                .filter { it != knownIndex }
                .map { MirrorEntry(it, mirrors[it]) }
            return@synchronized listOf(MirrorEntry(knownIndex, manual)) + rest
        }

        // R23：内置列表为空（开源版不提供任何具体线路）时，没有用户线路就没有候选，也不必读时钟
        if (mirrors.isEmpty()) return@synchronized emptyList()

        val now = clock()
        val usable = mirrors.indices.filter { cooldownUntil[it] <= now }
        val cooling = mirrors.indices.filter { cooldownUntil[it] > now }
        // preferred 正在冷却时**不能**排第一，否则"刚失败的镜像"依然会被第一个尝试，
        // failover 就白做了。冷却里的镜像统一排到最后。
        val head = if (preferred in usable) listOf(preferred) else emptyList()
        val ordered = (head + usable + cooling).distinct()
        ordered.map { MirrorEntry(it, mirrors[it]) }
    }

    private val _manualFailing = MutableStateFlow(false)

    /** 手动指定的线路是否刚刚失败过——UI 用来把那行标红，别让用户以为卡死了 */
    val manualFailingFlow: StateFlow<Boolean> = _manualFailing.asStateFlow()

    var manualFailing: Boolean
        get() = _manualFailing.value
        set(value) { _manualFailing.value = value }

    fun onSuccess(index: Int) = synchronized(lock) {
        manualFailing = false
        if (index < 0 || index >= mirrors.size) {
            // 手动填入的地址不在内置列表里，没有冷却状态可记，但展示的域名要更新
            refreshCurrentHost()
            return@synchronized
        }
        preferred = index
        failCount[index] = 0
        cooldownUntil[index] = 0
        _currentHost.value = mirrors[index].host
    }

    fun onFailure(index: Int) = synchronized(lock) {
        if (index < 0 || index >= mirrors.size) {
            manualFailing = true
            return@synchronized
        }
        failCount[index]++
        // 1/2/4/8/16/32 秒封顶
        val backoffSec = min(1L shl (failCount[index] - 1).coerceIn(0, 5), 32L)
        cooldownUntil[index] = clock() + backoffSec * 1000
    }
}

/** [index] 是 `mirrors` 的原始下标；-1 表示手动填入、不在内置列表里 */
data class MirrorEntry(val index: Int, val url: HttpUrl)
