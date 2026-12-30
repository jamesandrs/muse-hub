package com.bidunnn.musehub.feature.spoof

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegion
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.networkvpn.ExitTrace
import com.bidunnn.musehub.core.networkvpn.TraceVerifier
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.ui.feedback.ToastManager
import com.bidunnn.musehub.core.ui.feedback.ToastSeverity
import com.bidunnn.musehub.core.webviewengine.DevicePresetKind
import com.bidunnn.musehub.core.webviewengine.SpoofConfig
import com.bidunnn.musehub.core.webviewengine.SpoofScriptBuilder
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.Proxy
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class LeakCheckUiState(
    val testing: Boolean = false,
    val trace: ExitTrace? = null,
    val rttMs: Int? = null,
    val error: String? = null,
)

@HiltViewModel
class SpoofViewModel @Inject constructor(
    private val accountDao: AccountDao,
    private val webViewPool: WebViewPool,
    private val tunnelManager: TunnelManager,
    private val toastManager: ToastManager,
) : ViewModel() {
    private val registry = SupportedRegionRegistry.loadBundled()
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _leakCheck = MutableStateFlow(LeakCheckUiState())
    val leakCheck: StateFlow<LeakCheckUiState> = _leakCheck.asStateFlow()

    val regions: List<SupportedRegion> = registry.allRegions()
    fun regionById(id: String): SupportedRegion = registry.findById(id) ?: regions.first()
    fun decodeConfig(account: AccountEntity, region: SupportedRegion): SpoofConfig =
        runCatching { json.decodeFromString<SpoofConfig>(account.spoofConfigJson) }.getOrNull() ?: SpoofConfig.forRegion(region)
    fun tzPrompt(region: SupportedRegion): String = SpoofScriptBuilder.timezoneSyncPrompt(region.ianaTimezone)
    fun switchPreset(region: SupportedRegion, preset: DevicePresetKind): SpoofConfig = SpoofConfig.forRegion(region, preset)

    fun runLeakCheck(accountId: String) {
        viewModelScope.launch {
            _leakCheck.value = LeakCheckUiState(testing = true)
            val ep = tunnelManager.endpointFor(accountId)
            val res = if (ep != null) {
                TraceVerifier.probeThroughLocalProxy(host = ep.host, port = ep.port, proxyType = Proxy.Type.HTTP)
            } else {
                TraceVerifier.probeThroughLocalProxy(port = 0, proxyType = Proxy.Type.DIRECT)
            }
            _leakCheck.value = when (res) {
                is AppResult.Success -> LeakCheckUiState(testing = false, trace = res.value.first, rttMs = res.value.second)
                is AppResult.Failure -> LeakCheckUiState(testing = false, error = res.error.message)
            }
        }
    }

    fun saveAndReload(account: AccountEntity, regionPresetId: String, config: SpoofConfig, onSaved: () -> Unit) {
        viewModelScope.launch {
            accountDao.upsert(account.copy(regionPresetId = regionPresetId, spoofConfigJson = json.encodeToString(config)))
            webViewPool.sleep(account.id)
            onSaved()
            toastManager.show("Saved & reloaded ${account.displayName}", ToastSeverity.SUCCESS)
        }
    }
}
