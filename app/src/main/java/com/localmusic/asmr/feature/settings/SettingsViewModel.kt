package com.localmusic.asmr.feature.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.localmusic.asmr.data.remote.Mirrors
import com.localmusic.asmr.data.settings.SettingsStore
import com.localmusic.asmr.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val rootName: String = "",
    val sdName: String? = null,
    /** 本地页当前读取的根：internal（默认）/ sd（R14） */
    val activeRootKey: String = SettingsStore.LOCAL_ROOT_INTERNAL,
    val stopOnTaskRemoved: Boolean = true,
    val preferChineseLyric: Boolean = true,
    /** 详情页隐藏无效果音音频（R19，默认关） */
    val hideNoSe: Boolean = false,
    val domain: String = "",
    val manualMirror: Boolean = false,
    /** 第一次输入并绑定的默认线路；null = 还没填写过（「恢复默认线路」隐藏） */
    val mirrorDefault: String? = null,
    val manualFailing: Boolean = false,
)

/**
 * 设置页（PRD §4.7）。
 *
 * 所有行都是"读写同一个 DataStore key"，所以不缓存副本：
 * 直接 collect `SettingsStore` 的 Flow，改完立刻回流，界面不会出现"开关弹回去"。
 */
class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val settings = container.settings

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.root.collect { root ->
                _state.update { it.copy(rootName = root?.name.orEmpty()) }
            }
        }
        viewModelScope.launch {
            settings.sdRoot.collect { root ->
                _state.update { it.copy(sdName = root?.name?.takeIf { name -> name.isNotBlank() } ?: root?.uri?.lastPathSegment) }
            }
        }
        viewModelScope.launch {
            settings.activeLocalRoot.collect { key ->
                _state.update { it.copy(activeRootKey = key) }
            }
        }
        viewModelScope.launch {
            settings.stopOnTaskRemoved.collect { on ->
                _state.update { it.copy(stopOnTaskRemoved = on) }
            }
        }
        viewModelScope.launch {
            settings.preferChineseLyric.collect { on ->
                _state.update { it.copy(preferChineseLyric = on) }
            }
        }
        viewModelScope.launch {
            settings.hideNoSe.collect { on ->
                _state.update { it.copy(hideNoSe = on) }
            }
        }
        viewModelScope.launch {
            settings.mirrorOverride.collect { override ->
                _state.update { it.copy(manualMirror = !override.isNullOrBlank()) }
            }
        }
        viewModelScope.launch {
            settings.mirrorDefault.collect { default ->
                _state.update { it.copy(mirrorDefault = default) }
            }
        }
        viewModelScope.launch {
            container.remote.router.currentHost.collect { host ->
                _state.update { it.copy(domain = host) }
            }
        }
        viewModelScope.launch {
            container.remote.router.manualFailingFlow.collect { failing ->
                _state.update { it.copy(manualFailing = failing) }
            }
        }
    }

    fun setStopOnTaskRemoved(stop: Boolean) {
        viewModelScope.launch { settings.setStopOnTaskRemoved(stop) }
    }

    fun setPreferChineseLyric(prefer: Boolean) {
        viewModelScope.launch { settings.setPreferChineseLyric(prefer) }
    }

    fun setHideNoSe(hide: Boolean) {
        viewModelScope.launch { settings.setHideNoSe(hide) }
    }

    /**
     * 校验并保存线路（R23）：只校验 URL 格式（[Mirrors.normalizeManual]），不联网探测。
     * 格式不合法返回 false —— 不落盘、不绑定默认线路，弹窗据此提示错误。
     * 第一次保存由 [SettingsStore.saveMirrorLine] 原子绑定为默认线路；
     * 当前线路的生效由 `AppContainer` 的单一 collector 负责，这里不直接写 router。
     */
    fun saveMirror(raw: String): Boolean {
        val line = Mirrors.normalizeManual(raw) ?: return false
        viewModelScope.launch { settings.saveMirrorLine(line) }
        return true
    }

    /** 「恢复默认线路」：把当前线路改回第一次输入并绑定的那条 */
    fun restoreDefaultMirror() {
        viewModelScope.launch { settings.restoreDefaultMirrorLine() }
    }

    fun setInternalRoot(uri: Uri) {
        viewModelScope.launch {
            val name = container.localLibrary.readRootName(uri).orEmpty()
            settings.setRoot(uri, name)
        }
    }

    /** 添加 SD 卡后自动切到它（R14，用户确认 B）：否则用户会以为"加了但本地页读不到" */
    fun setSdRoot(uri: Uri) {
        viewModelScope.launch {
            val name = container.localLibrary.readRootName(uri).orEmpty()
            settings.setSdRoot(uri, name)
            settings.setActiveLocalRoot(SettingsStore.LOCAL_ROOT_SD)
        }
    }

    fun setActiveRoot(key: String) {
        viewModelScope.launch { settings.setActiveLocalRoot(key) }
    }

    fun clearSdRoot() {
        viewModelScope.launch { settings.clearSdRoot() }
    }

    /** PRD §5.5：保活引导弹过一次后 7 天内不再主动弹 */
    fun markKeepaliveShown() {
        viewModelScope.launch { settings.markKeepaliveShown() }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container) }
        }
    }
}
