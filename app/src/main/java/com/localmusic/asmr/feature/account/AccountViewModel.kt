package com.localmusic.asmr.feature.account

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.localmusic.asmr.R
import com.localmusic.asmr.core.error.ErrorMapper
import com.localmusic.asmr.core.error.ErrorMessages
import com.localmusic.asmr.data.auth.AuthState
import com.localmusic.asmr.data.remote.ReviewFilter
import com.localmusic.asmr.data.remote.dto.LoginRequest
import com.localmusic.asmr.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

/** 登录失败要归到"账号密码错"的状态码：站点对密码错回 401，对参数缺失回 400/422 */
private val CREDENTIAL_FAIL_CODES = setOf(400, 401, 403, 419, 422)

data class AccountUiState(
    val loggingIn: Boolean = false,
    /** 弹窗里那一行红字；null 表示没有错误 */
    val errorRes: Int? = null,
    val loggedIn: Boolean = false,
    val userName: String? = null,
    /** 是否已经读完本地凭据（`AuthState.Unknown` 时界面显示占位，避免"未登录"闪一下再变已登录） */
    val ready: Boolean = false,
    /** 收藏页显示哪一类（PRD FR-A4） */
    val collectionList: ReviewFilter = ReviewFilter.DEFAULT,
    /** 设置页可选的档位：取值没确认的那档不会进来（见 `ReviewFilter.selectable`） */
    val collectionChoices: List<ReviewFilter> = ReviewFilter.selectable,
)

/**
 * 登录 / 退出（PRD FR-A1 / FR-A12）。
 *
 * 三条纪律：
 * 1. **密码只在这一层的局部变量里活一次调用**——不进 state、不进 DataStore、不进日志，
 *    所以转屏重建后输入框是空的，这是刻意的。
 * 2. 登录态本身**不在这里另存一份**，直接看 `AuthStore.state`（TDD 避坑 29：只认 token 是否存在）。
 * 3. 失败不吞：账号密码错给一条专门文案，其余交给 `ErrorMapper` 的统一口径。
 */
class AccountViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AccountUiState())
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.authStore.state.collect { auth ->
                val name = when (auth) {
                    is AuthState.LoggedIn -> auth.name
                    is AuthState.Expired -> auth.name
                    else -> null
                }
                _state.update {
                    it.copy(
                        loggedIn = auth is AuthState.LoggedIn,
                        userName = name,
                        ready = auth !is AuthState.Unknown,
                    )
                }
            }
        }
        viewModelScope.launch {
            container.settings.collectionList.collect { stored ->
                _state.update { it.copy(collectionList = ReviewFilter.ofStorage(stored)) }
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorRes = null) }
    }

    fun login(name: String, password: String) {
        val account = name.trim()
        if (account.isEmpty() || password.isEmpty()) {
            _state.update { it.copy(errorRes = R.string.account_error_empty) }
            return
        }
        if (_state.value.loggingIn) return

        _state.update { it.copy(loggingIn = true, errorRes = null) }

        viewModelScope.launch {
            try {
                val response = container.remote.api.login(LoginRequest(name = account, password = password))
                val token = response.token?.takeIf { it.isNotBlank() }
                val accepted = response.user?.loggedIn != false && token != null
                if (accepted && token != null) {
                    // 落盘失败（Keystore 生成不出来）也照常进登录态：本次进程内可用，重启后需重登
                    container.authStore.login(token, response.user?.name ?: account)
                    _state.update { it.copy(loggingIn = false, errorRes = null) }
                } else {
                    _state.update {
                        it.copy(loggingIn = false, errorRes = R.string.account_error_credentials)
                    }
                }
            } catch (e: HttpException) {
                Log.e(TAG, "login rejected: ${e.code()}", e)
                _state.update {
                    it.copy(
                        loggingIn = false,
                        errorRes = if (e.code() in CREDENTIAL_FAIL_CODES) {
                            R.string.account_error_credentials
                        } else {
                            ErrorMessages.resOf(ErrorMapper.of(e))
                        },
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "login failed", e)
                _state.update {
                    it.copy(loggingIn = false, errorRes = ErrorMessages.resOf(ErrorMapper.of(e)))
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            container.authStore.logout()
            _state.update { it.copy(errorRes = null) }
        }
    }

    /** 收藏页显示哪一类（PRD FR-A4；取值没确认的那档不会出现在可选列表里） */
    fun setCollectionList(filter: ReviewFilter) {
        viewModelScope.launch {
            container.settings.setCollectionList(filter.storageValue)
        }
    }

    companion object {
        private const val TAG = "Account"

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { AccountViewModel(container) }
        }
    }
}
