package com.localmusic.asmr.data.remote

import com.localmusic.asmr.data.remote.interceptor.AuthInterceptor
import com.localmusic.asmr.data.remote.interceptor.HeaderPolicyInterceptor
import com.localmusic.asmr.data.remote.interceptor.MirrorFailoverInterceptor
import com.localmusic.asmr.data.remote.interceptor.ThrottleInterceptor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * 网络层的装配点。
 *
 * 全工程**只有这里**创建 OkHttpClient：镜像切换、限流、请求头都从这里挂上去，
 * Coil 加载封面也必须复用同一个实例，否则封面会绕过线路直接打到占位域名。
 *
 * [tokenProvider] / [onAuthExpired] 由 `AppContainer` 用 `AuthStore` 的两个方法注入。
 * 刻意不直接依赖 `AuthStore`：网络层只需要"读一个字符串"和"通知一声"，
 * 这样它就不必知道凭据是怎么加密、存在哪（S8 计划 §5.2）。
 *
 * R23：开源版**不内置任何具体线路链接**，`MirrorRouter` 的内置列表为空；
 * 唯一可用线路来自用户填写的 override（由 `AppContainer` 从 DataStore 恢复后注入）。
 */
class RemoteModule(
    private val tokenProvider: () -> String? = { null },
    private val onAuthExpired: () -> Unit = {},
) {

    val router: MirrorRouter = MirrorRouter(emptyList())

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        // 顺序有意义：先限流（且只限 API 域），再决定打哪个线路（CDN 原样放行），最后补头。
        // AuthInterceptor 必须排在最后（最内层）：MirrorFailover 内部会改写 host，
        // 只有挂在它内层，才能保证每次尝试都是"改写后的真实域名 + 正确的 Authorization"。
        .addInterceptor(ThrottleInterceptor(router))
        .addInterceptor(MirrorFailoverInterceptor(router))
        .addInterceptor(HeaderPolicyInterceptor())
        .addInterceptor(
            AuthInterceptor(
                tokenProvider = tokenProvider,
                onExpired = onAuthExpired,
                manualHostProvider = { router.override?.host },
            )
        )
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val api: AsmrApi = Retrofit.Builder()
        // 占位域名（RFC 2606 保留）：真实请求由 MirrorFailoverInterceptor 改写到用户填写的线路
        .baseUrl("https://${Mirrors.PLACEHOLDER_HOST}/")
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(AsmrApi::class.java)

    private val _lineReady = MutableStateFlow(false)

    /** DataStore 里的线路是否已经恢复过一次（避免在线页把"还没读完"误判成"没有线路"） */
    val lineReady: StateFlow<Boolean> = _lineReady.asStateFlow()

    /**
     * 应用当前线路（PRD FR-O8 / R23）。
     *
     * 解析只在 [Mirrors.parseManual] 一处做——别处再写一遍 `"https://$it"`，
     * 用户填 `https://...` 时就会拼成 `https://https://...`，
     * `toHttpUrlOrNull()` 返回 null，线路被静默丢掉且没有任何提示。
     *
     * null / 空串 / 非法值都表示"没有配置线路"：网络层会拒绝发请求。
     */
    fun applyOverride(raw: String?) {
        router.override = Mirrors.parseManual(raw)
        router.manualFailing = false
        router.refreshCurrentHost()
        _lineReady.value = true
    }

    /** 当前实际会用到的域名（用户填写的线路；未配置时为空串） */
    fun currentDomain(): String = router.currentHost.value
}
