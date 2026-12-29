package com.bidunnn.musehub.feature.spoof

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.common.SupportedRegion
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.webviewengine.DevicePresetKind
import com.bidunnn.musehub.core.webviewengine.SpoofConfig
import com.bidunnn.musehub.core.webviewengine.SpoofScriptBuilder
import com.bidunnn.musehub.core.webviewengine.WebViewPool
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@HiltViewModel
class SpoofViewModel @Inject constructor(
    private val accountDao: AccountDao,
    private val webViewPool: WebViewPool,
) : ViewModel() {
    private val registry = SupportedRegionRegistry.loadBundled()
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val regions: List<SupportedRegion> = registry.allRegions()
    fun regionById(id: String): SupportedRegion = registry.findById(id) ?: regions.first()
    fun decodeConfig(account: AccountEntity, region: SupportedRegion): SpoofConfig =
        runCatching { json.decodeFromString<SpoofConfig>(account.spoofConfigJson) }.getOrNull() ?: SpoofConfig.forRegion(region)
    fun tzPrompt(region: SupportedRegion): String = SpoofScriptBuilder.timezoneSyncPrompt(region.ianaTimezone)

    fun saveAndReload(account: AccountEntity, regionPresetId: String, config: SpoofConfig, onSaved: () -> Unit) {
        viewModelScope.launch {
            accountDao.upsert(
                account.copy(
                    regionPresetId = regionPresetId,
                    spoofConfigJson = json.encodeToString(config),
                ),
            )
            // Recycle WebView so document-start spoof script re-applies cleanly on next open
            webViewPool.sleep(account.id)
            onSaved()
        }
    }

    fun switchPreset(region: SupportedRegion, preset: DevicePresetKind): SpoofConfig = SpoofConfig.forRegion(region, preset)
}
