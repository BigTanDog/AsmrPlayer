package com.localmusic.asmr.data.auth

import com.localmusic.asmr.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 登录态的唯一持有者（TDD §6.9）。
 *
 * 三件事必须理解清楚，否则会写出"偶发 401"这种查不出来的 bug：
 *
 * 1. **DataStore 是异步的，拦截器是同步的。**
 *    OkHttp 的 `intercept` 不能挂起，所以这里维护一份 `@Volatile` 明文缓存，
 *    拦截器只读 [currentToken]，**不阻塞、不 runBlocking**。
 *    需要登录态的页面在首次请求前调 [ensureLoaded]。
 *
 * 2. **清 token 必须"立刻生效"**。
 *    [onAuthExpired] 先同步把内存里的 token 抹掉，再异步清库——否则清库那几毫秒里
 *    还在飞的请求会带着已经失效的 token 再打一次，服务端又回 401。
 *
 * 3. **自带作用域。**
 *    `AppContainer` 里没有 `applicationScope`（S8 计划 §5.1 明确不加），
 *    所以这里自己持有一个 IO 作用域，构造参数可注入，单测传 TestScope。
 */
class AuthStore(
    private val settings: SettingsStore,
    private val codec: AuthTokenCodec,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    @Volatile
    private var cachedToken: String? = null

    /** 上次登录的用户名。失效之后仍然要记得，用来显示「登录已失效 · xxx」 */
    @Volatile
    private var lastName: String? = null

    @Volatile
    private var loaded = false

    private val loadMutex = Mutex()

    private val _state = MutableStateFlow<AuthState>(AuthState.Unknown)

    /** 初值是 [AuthState.Unknown]，不是 Anonymous（DSH 审阅第 6 条：否则冷启动会闪） */
    val state: StateFlow<AuthState> = _state.asStateFlow()

    /** 拦截器用的同步读法（IO 线程），未加载时为 null = 匿名请求，不阻塞 */
    fun currentToken(): String? = cachedToken

    /** 应用启动时点火，别在主线程等 */
    fun warmUp() {
        scope.launch { ensureLoaded() }
    }

    /** 幂等：读一次 DataStore，把状态推到非 Unknown */
    suspend fun ensureLoaded() {
        if (loaded) return
        loadMutex.withLock {
            if (loaded) return
            withContext(Dispatchers.IO) {
                val enc = settings.authTokenEnc.first()
                val name = settings.authUserName.first()
                val expiredAt = settings.authExpiresHint.first()
                val token = codec.decode(enc)

                cachedToken = token
                lastName = name
                loaded = true

                _state.value = authStateOf(token, name, expiredAt)

                // 有密文却解不开：换机 / 恢复备份 / 系统重置后的正常路径（TDD §6.9.3）。
                // 按"没有 token"处理，但要让用户看到「请重新登录」，而不是静默变匿名。
                if (enc != null && token == null) {
                    val now = System.currentTimeMillis()
                    _state.value = AuthState.Expired(name, now)
                    scope.launch {
                        settings.clearAuthToken()
                        settings.setAuthExpiresHint(now)
                    }
                }
            }
        }
    }

    /**
     * 登录成功：先落内存（让之后立刻发出的请求就带上），再落盘。
     *
     * @return 密文是否成功落盘。false 表示只有本次进程内有效（Keystore 生成失败），
     *         重启后要重新登录——界面不必提示，因为功能当下是好的。
     */
    suspend fun login(token: String, name: String?): Boolean {
        val plain = token.trim()
        if (plain.isEmpty()) return false

        cachedToken = plain
        lastName = name
        loaded = true
        _state.value = AuthState.LoggedIn(name)

        val enc = codec.encode(plain) ?: return false
        withContext(Dispatchers.IO) {
            settings.setAuthToken(enc)
            settings.setAuthUserName(name)
            // 登录成功把"上次失效时间"清掉，否则下次冷启动会显示"登录已失效"
            settings.setAuthExpiresHint(0L)
        }
        return true
    }

    /** 退出登录：凭据清干净，**不碰 `ProgressStore`**（PRD FR-A12） */
    suspend fun logout() {
        cachedToken = null
        lastName = null
        loaded = true
        _state.value = AuthState.Anonymous
        withContext(Dispatchers.IO) { settings.clearAuth() }
    }

    /**
     * 服务端判定 token 失效（401 / 419，且**这次请求确实带了 token**）。
     *
     * 非挂起：拦截器在 OkHttp 线程里调它，只能同步改内存 + 派一个协程去清库。
     * 已经是匿名态时直接返回——匿名请求被站点要求登录（P4 风险）不该改写这里的状态。
     */
    fun onAuthExpired() {
        if (cachedToken == null) return
        val name = lastName
        val now = System.currentTimeMillis()
        cachedToken = null
        _state.value = AuthState.Expired(name, now)
        scope.launch {
            settings.clearAuthToken()
            settings.setAuthExpiresHint(now)
        }
    }
}
