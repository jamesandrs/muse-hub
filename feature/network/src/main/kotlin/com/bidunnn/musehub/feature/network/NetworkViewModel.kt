package com.bidunnn.musehub.feature.network

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SlotAllocator
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.TunnelConfigEntity
import com.bidunnn.musehub.core.database.TunnelDao
import com.bidunnn.musehub.core.database.TunnelKind
import com.bidunnn.musehub.core.networkvpn.ClashPortScanner
import com.bidunnn.musehub.core.networkvpn.ProxyUriParser
import com.bidunnn.musehub.core.networkvpn.ResolvedTunnelConfig
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.security.SecretVault
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class NetworkViewModel @Inject constructor(
    private val accountDao: AccountDao,
    private val tunnelDao: TunnelDao,
    private val secretVault: SecretVault,
    private val tunnelManager: TunnelManager,
) : ViewModel() {
    private val registry = SupportedRegionRegistry.loadBundled()

    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val configs: StateFlow<List<TunnelConfigEntity>> = tunnelDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val states: StateFlow<Map<String, TunnelState>> = tunnelManager.states

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _openLocalPorts = MutableStateFlow<List<Int>>(emptyList())
    val openLocalPorts: StateFlow<List<Int>> = _openLocalPorts.asStateFlow()

    private val _allowAnySupported = MutableStateFlow(false)
    val allowAnySupported: StateFlow<Boolean> = _allowAnySupported.asStateFlow()

    private val _killSwitch = MutableStateFlow(true)
    val killSwitch: StateFlow<Boolean> = _killSwitch.asStateFlow()

    fun setAllowAnySupported(v: Boolean) {
        _allowAnySupported.value = v
        viewModelScope.launch { configs.value.forEach { tunnelDao.upsert(it.copy(allowAnySupportedRegion = v)) } }
    }
    fun setKillSwitch(v: Boolean) {
        _killSwitch.value = v
        viewModelScope.launch { configs.value.forEach { tunnelDao.upsert(it.copy(killSwitchEnabled = v)) } }
    }
    fun clearNotice() { _notice.value = null }
    fun prepareVpnConsent(): Intent? = tunnelManager.prepareVpnConsent()

    fun scanLocalPorts() {
        viewModelScope.launch {
            val found = ClashPortScanner.findOpenLocalPorts()
            _openLocalPorts.value = found
            _notice.value = if (found.isEmpty()) "No local proxy ports detected (7890/7891/10808)" else "Found local ports: ${found.joinToString()}"
        }
    }

    fun connectProxy(account: AccountEntity, rawProxy: String) {
        viewModelScope.launch {
            val parsed = when (val p = ProxyUriParser.parse(rawProxy)) {
                is AppResult.Success -> p.value
                is AppResult.Failure -> { _notice.value = p.error.message; return@launch }
            }
            val secretRef = "proxy_${account.id}"
            if (!parsed.password.isNullOrEmpty() || !parsed.username.isNullOrEmpty()) {
                secretVault.put(secretRef, "${parsed.username.orEmpty()}:${parsed.password.orEmpty()}")
            }
            val targetCountry = registry.findById(account.regionPresetId)?.countryCode ?: "SG"
            val port = account.assignedSlotIndex?.let { SlotAllocator.portForSlot(it) } ?: 0
            val cfgId = "tun_${account.id}"
            tunnelDao.upsert(
                TunnelConfigEntity(
                    id = cfgId,
                    accountId = account.id,
                    kind = parsed.kind,
                    targetRegionCode = targetCountry,
                    allowAnySupportedRegion = _allowAnySupported.value,
                    killSwitchEnabled = _killSwitch.value,
                    host = parsed.host,
                    port = parsed.port,
                    secretRef = secretRef,
                ),
            )
            val res = tunnelManager.startAndVerifyProxy(
                accountId = account.id,
                config = ResolvedTunnelConfig(
                    configId = cfgId,
                    accountId = account.id,
                    kind = parsed.kind,
                    targetRegionCode = targetCountry,
                    allowAnySupportedRegion = _allowAnySupported.value,
                    killSwitchEnabled = _killSwitch.value,
                    preferredLocalPort = port,
                    upstreamProxy = parsed,
                ),
            )
            _notice.value = when (res) {
                is AppResult.Success -> "Verified ${parsed.toRedactedString()} -> ${res.value.proxyRule}"
                is AppResult.Failure -> res.error.message
            }
        }
    }

    fun connectWireGuard(account: AccountEntity, confText: String) {
        if (confText.isBlank()) { _notice.value = "Paste a WireGuard .conf first"; return }
        viewModelScope.launch {
            val secretRef = "wg_${account.id}"
            secretVault.put(secretRef, confText)
            val targetCountry = registry.findById(account.regionPresetId)?.countryCode ?: "SG"
            val cfgId = "tun_${account.id}"
            tunnelDao.upsert(
                TunnelConfigEntity(
                    id = cfgId,
                    accountId = account.id,
                    kind = TunnelKind.WIREGUARD,
                    targetRegionCode = targetCountry,
                    allowAnySupportedRegion = _allowAnySupported.value,
                    killSwitchEnabled = _killSwitch.value,
                    secretRef = secretRef,
                ),
            )
            val res = tunnelManager.startWireGuardAndVerify(account.id, confText, targetCountry, _allowAnySupported.value)
            _notice.value = when (res) {
                is AppResult.Success -> when (val s = res.value) {
                    is TunnelState.VerifiedConnected -> "WireGuard verified: ${s.trace.countryCode} (${s.rttMs} ms)"
                    is TunnelState.FailedBlocked -> s.reason
                    else -> "WireGuard updating"
                }
                is AppResult.Failure -> res.error.message
            }
        }
    }


    fun connectAutoWarp(account: AccountEntity) {
        viewModelScope.launch {
            _notice.value = "Registering/connecting Cloudflare WARP & checking endpoints..."
            val targetCountry = registry.findById(account.regionPresetId)?.countryCode ?: "SG"
            val res = tunnelManager.autoConnectWarp(
                accountId = account.id,
                preferredRegionCode = targetCountry,
                requireExactRegion = false,
            )
            _notice.value = when (res) {
                is AppResult.Success -> when (val st = res.value) {
                    is TunnelState.VerifiedConnected -> {
                        val matchedPreset = registry.findByCountryCode(st.trace.countryCode).firstOrNull()
                        if (matchedPreset != null && matchedPreset.id != account.regionPresetId) {
                            accountDao.upsert(account.copy(regionPresetId = matchedPreset.id))
                        }
                        "WARP connected: ${st.trace.countryCode} (${st.trace.colo}) · ${st.rttMs} ms · Spoof aligned"
                    }
                    is TunnelState.FailedBlocked -> st.reason
                    else -> "WARP updating"
                }
                is AppResult.Failure -> res.error.message
            }
        }
    }

    fun resetWarpId(account: AccountEntity) {
        viewModelScope.launch {
            tunnelManager.resetWarpIdentity(account.id)
            _notice.value = "WARP identity reset for ${account.displayName} — tap Auto-connect WARP for a fresh key"
        }
    }

    fun disconnect(accountId: String) {
        tunnelManager.stopAccount(accountId)
        viewModelScope.launch { tunnelManager.stopAllWireGuard() }
        _notice.value = "Disconnected"
    }
}
