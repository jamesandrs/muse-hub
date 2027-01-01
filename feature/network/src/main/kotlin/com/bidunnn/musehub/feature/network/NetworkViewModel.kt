package com.bidunnn.musehub.feature.network

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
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
import com.bidunnn.musehub.core.database.VpnConflictPolicy
import com.bidunnn.musehub.core.networkvpn.AccountSecretKeys
import com.bidunnn.musehub.core.networkvpn.ClashPortScanner
import com.bidunnn.musehub.core.networkvpn.ProfileNetworkBindingStore
import com.bidunnn.musehub.core.networkvpn.ProxyUriParser
import com.bidunnn.musehub.core.networkvpn.ResolvedTunnelConfig
import com.bidunnn.musehub.core.networkvpn.SharedConfigGroup
import com.bidunnn.musehub.core.networkvpn.TunnelConfigIdentity
import com.bidunnn.musehub.core.networkvpn.TunnelConnectResult
import com.bidunnn.musehub.core.networkvpn.TunnelManager
import com.bidunnn.musehub.core.networkvpn.TunnelMutationPlan
import com.bidunnn.musehub.core.networkvpn.TunnelMutationScope
import com.bidunnn.musehub.core.networkvpn.TunnelOperation
import com.bidunnn.musehub.core.networkvpn.TunnelProfile
import com.bidunnn.musehub.core.networkvpn.TunnelState
import com.bidunnn.musehub.core.networkvpn.VpnTunnelCoordinator
import com.bidunnn.musehub.core.networkvpn.WarpIdentityManager
import com.bidunnn.musehub.core.security.SecretVault
import com.bidunnn.musehub.core.ui.feedback.ToastManager
import com.bidunnn.musehub.core.ui.feedback.ToastSeverity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PendingSharedActionUi(
    val title: String,
    val affectedNames: String,
    val actingName: String,
)

@HiltViewModel
class NetworkViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accountDao: AccountDao,
    private val tunnelDao: TunnelDao,
    private val secretVault: SecretVault,
    private val tunnelManager: TunnelManager,
    private val bindingStore: ProfileNetworkBindingStore,
    private val warpIdentityManager: WarpIdentityManager,
    private val toastManager: ToastManager,
) : ViewModel() {
    private val registry = SupportedRegionRegistry.loadBundled()

    val accounts: StateFlow<List<AccountEntity>> = accountDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val configs: StateFlow<List<TunnelConfigEntity>> = tunnelDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val states: StateFlow<Map<String, TunnelState>> = tunnelManager.states

    private val _pickedConfName = MutableStateFlow<String?>(null)
    val pickedConfName: StateFlow<String?> = _pickedConfName.asStateFlow()

    private val _openLocalPorts = MutableStateFlow<List<Int>>(emptyList())
    val openLocalPorts: StateFlow<List<Int>> = _openLocalPorts.asStateFlow()

    private val _allowAnySupported = MutableStateFlow(false)
    val allowAnySupported: StateFlow<Boolean> = _allowAnySupported.asStateFlow()

    private val _killSwitch = MutableStateFlow(true)
    val killSwitch: StateFlow<Boolean> = _killSwitch.asStateFlow()

    private val _warpPlusMasked = MutableStateFlow<String?>(null)
    val warpPlusMasked: StateFlow<String?> = _warpPlusMasked.asStateFlow()

    private val _warpDeviceTag = MutableStateFlow<String?>(null)
    val warpDeviceTag: StateFlow<String?> = _warpDeviceTag.asStateFlow()

    private val _bootstrapHandshake = MutableStateFlow(true)
    val bootstrapHandshake: StateFlow<Boolean> = _bootstrapHandshake.asStateFlow()

    private var activeAccountId: String? = null

    private val _sharedGroups = MutableStateFlow<Map<String, SharedConfigGroup>>(emptyMap())
    val sharedGroups: StateFlow<Map<String, SharedConfigGroup>> = _sharedGroups.asStateFlow()

    private val _pendingSharedAction = MutableStateFlow<PendingSharedActionUi?>(null)
    val pendingSharedAction: StateFlow<PendingSharedActionUi?> = _pendingSharedAction.asStateFlow()
    private var pendingSharedApplyAll: (suspend () -> Unit)? = null
    private var pendingSharedClone: (suspend () -> Unit)? = null

    init {
        viewModelScope.launch {
            accountDao.observeAll().collect { accs -> refreshSharedGroups(accs) }
        }
    }

    private suspend fun refreshSharedGroups(accs: List<AccountEntity>) {
        val bindings = bindingStore.loadAllConfBindings(accs.map { it.id })
        val profiles = accs.map { a ->
            TunnelProfile(a.id, a.displayName, bindings[a.id]?.configId, bindings[a.id]?.fileName, a.regionPresetId, a.assignedSlotIndex, a.vpnConflictPolicy)
        }
        val map = mutableMapOf<String, SharedConfigGroup>()
        profiles.forEach { p ->
            val group = VpnTunnelCoordinator.sharedGroup(p, profiles)
            if (group != null) map[p.accountId] = group
        }
        _sharedGroups.value = map
    }

    fun setConflictPolicy(account: AccountEntity, policy: VpnConflictPolicy) {
        viewModelScope.launch { accountDao.upsert(account.copy(vpnConflictPolicy = policy)) }
    }

    private suspend fun planShared(operation: TunnelOperation, account: AccountEntity): Pair<TunnelMutationPlan, List<TunnelProfile>> {
        val accs = accountDao.getAll()
        val bindings = bindingStore.loadAllConfBindings(accs.map { it.id })
        val profiles = accs.map { a ->
            TunnelProfile(a.id, a.displayName, bindings[a.id]?.configId, bindings[a.id]?.fileName, a.regionPresetId, a.assignedSlotIndex, a.vpnConflictPolicy)
        }
        val acting = profiles.firstOrNull { it.accountId == account.id }
            ?: TunnelProfile(account.id, account.displayName, bindings[account.id]?.configId, bindings[account.id]?.fileName, account.regionPresetId, account.assignedSlotIndex, account.vpnConflictPolicy)
        return VpnTunnelCoordinator.planMutation(operation, acting, profiles, null) to profiles
    }

    private fun presentSharedAction(
        operation: TunnelOperation,
        acting: AccountEntity,
        affected: List<TunnelProfile>,
        applyAll: suspend () -> Unit,
        clone: suspend () -> Unit,
    ) {
        pendingSharedApplyAll = applyAll
        pendingSharedClone = clone
        _pendingSharedAction.value = PendingSharedActionUi(
            title = when (operation) {
                TunnelOperation.DISCONNECT -> "Disconnect shared config?"
                TunnelOperation.EDIT_CONF -> "Edit shared config?"
                TunnelOperation.CHANGE_REGION -> "Change shared region?"
                TunnelOperation.RESET_WARP -> "Reset shared WARP ID?"
                TunnelOperation.DELETE_CONF -> "Delete shared config?"
            },
            affectedNames = affected.joinToString(", ") { it.displayName },
            actingName = acting.displayName,
        )
    }

    fun applyPendingSharedAction(scope: TunnelMutationScope) {
        viewModelScope.launch {
            val applyAll = pendingSharedApplyAll
            val clone = pendingSharedClone
            pendingSharedApplyAll = null
            pendingSharedClone = null
            _pendingSharedAction.value = null
            when (scope) {
                TunnelMutationScope.APPLY_TO_ALL -> applyAll?.invoke()
                TunnelMutationScope.CLONE_SEPARATE -> clone?.invoke()
                TunnelMutationScope.CANCEL -> Unit
            }
        }
    }

    fun setBootstrapHandshake(enabled: Boolean) {
        _bootstrapHandshake.value = enabled
    }

    fun setAllowAnySupported(v: Boolean) {
        _allowAnySupported.value = v
        viewModelScope.launch { configs.value.forEach { tunnelDao.upsert(it.copy(allowAnySupportedRegion = v)) } }
    }

    fun setKillSwitch(v: Boolean) {
        _killSwitch.value = v
        viewModelScope.launch { configs.value.forEach { tunnelDao.upsert(it.copy(killSwitchEnabled = v)) } }
    }

    fun prepareVpnConsent(): Intent? = tunnelManager.prepareVpnConsent()

    fun restorePickedConf(account: AccountEntity) {
        activeAccountId = account.id
        viewModelScope.launch {
            val binding = (bindingStore.loadActiveConf(account.id) as? AppResult.Success)?.value
            val masked = (bindingStore.maskedWarpPlusLicense(account.id) as? AppResult.Success)?.value
            val tag = warpIdentityManager.loadIdentity(account.id)?.deviceTag
                ?: warpIdentityManager.loadRegistration(account.id)?.deviceId
            if (activeAccountId != account.id) return@launch
            _pickedConfName.value = binding?.fileName
            _warpPlusMasked.value = masked
            _warpDeviceTag.value = tag
        }
    }

    fun connectSelected(account: AccountEntity) {
        viewModelScope.launch {
            val binding = (bindingStore.loadActiveConf(account.id) as? AppResult.Success)?.value
            if (binding != null) {
                connectWireGuard(account, binding.confText, binding.fileName)
            } else {
                connectAutoWarp(account)
            }
        }
    }

    fun selectRegion(account: AccountEntity, countryCode: String) {
        val preset = registry.findByCountryCode(countryCode).firstOrNull() ?: return
        viewModelScope.launch {
            val (plan, _) = planShared(TunnelOperation.CHANGE_REGION, account)
            if (plan is TunnelMutationPlan.RequiresConfirmation) {
                presentSharedAction(
                    operation = TunnelOperation.CHANGE_REGION,
                    acting = account,
                    affected = plan.affected,
                    applyAll = {
                        val wasActive = plan.affected.any { states.value[it.accountId] is TunnelState.VerifiedConnected }
                        plan.affected.forEach { p ->
                            val acc = accountDao.getById(p.accountId) ?: return@forEach
                            accountDao.upsert(acc.copy(regionPresetId = preset.id))
                            configs.value.filter { it.accountId == acc.id }.forEach { cfg ->
                                tunnelDao.upsert(cfg.copy(targetRegionCode = preset.countryCode))
                            }
                        }
                        if (wasActive) {
                            plan.affected.forEach { p -> tunnelManager.stopAccount(p.accountId) }
                            val updated = accountDao.getById(account.id)
                            if (updated != null) retryTunnel(updated)
                        }
                    },
                    clone = {
                        val wasActive = states.value[account.id] is TunnelState.VerifiedConnected
                        bindingStore.cloneConfToSeparateConfig(account.id)
                        accountDao.upsert(account.copy(regionPresetId = preset.id))
                        configs.value.filter { it.accountId == account.id }.forEach { cfg ->
                            tunnelDao.upsert(cfg.copy(targetRegionCode = preset.countryCode))
                        }
                        if (wasActive) {
                            tunnelManager.stopAccount(account.id)
                            val updated = accountDao.getById(account.id)
                            if (updated != null) retryTunnel(updated)
                        }
                    },
                )
                return@launch
            }
            accountDao.upsert(account.copy(regionPresetId = preset.id))
            configs.value.filter { it.accountId == account.id }.forEach { cfg ->
                tunnelDao.upsert(cfg.copy(targetRegionCode = preset.countryCode))
            }
            toastManager.show("Exit region set to ${preset.countryCode} (${preset.cityName})", ToastSeverity.INFO)
        }
    }

    fun saveWarpPlusLicense(account: AccountEntity, rawLicense: String, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            when (val saved = bindingStore.saveWarpPlusLicense(account.id, rawLicense)) {
                is AppResult.Success -> {
                    _warpPlusMasked.value = (bindingStore.maskedWarpPlusLicense(account.id) as? AppResult.Success)?.value
                    onSaved()
                    toastManager.show("WARP+ license saved (masked)", ToastSeverity.SUCCESS)
                }
                is AppResult.Failure -> toastManager.show(saved.error.message, ToastSeverity.ERROR)
            }
        }
    }

    fun retryTunnel(account: AccountEntity) {
        viewModelScope.launch {
            val targetCountry = registry.findById(account.regionPresetId)?.countryCode ?: "SG"
            when (val result = tunnelManager.retryTunnel(account.id, targetCountry, _allowAnySupported.value)) {
                is AppResult.Success -> when (val state = result.value) {
                    is TunnelState.VerifiedConnected -> toastManager.show(
                        "Tunnel verified: ${state.trace.countryCode} (${state.trace.colo}) · ${state.rttMs} ms",
                        ToastSeverity.SUCCESS,
                    )
                    is TunnelState.FailedBlocked -> toastManager.show(state.reason, ToastSeverity.ERROR)
                    else -> Unit
                }
                is AppResult.Failure -> toastManager.show(result.error.message, ToastSeverity.ERROR)
            }
        }
    }

    fun scanLocalPorts() {
        viewModelScope.launch {
            val found = ClashPortScanner.findOpenLocalPorts()
            _openLocalPorts.value = found
            if (found.isEmpty()) {
                toastManager.show("No local proxy ports detected (7890/7891/10808)", ToastSeverity.WARNING)
            } else {
                toastManager.show("Found local ports: ${found.joinToString()}", ToastSeverity.INFO)
            }
        }
    }

    fun importWireGuardConfFile(account: AccountEntity, uri: Uri) {
        viewModelScope.launch {
            val read = withContext(Dispatchers.IO) {
                try {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: "wireguard.conf"
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    if (text == null) null else name to text
                } catch (_: Exception) { null }
            }
            if (read == null) {
                toastManager.show("Unable to read .conf file", ToastSeverity.ERROR)
                return@launch
            }
            val (name, confText) = read
            if (!confText.contains("[Interface]") || !confText.contains("[Peer]")) {
                toastManager.show("Invalid WireGuard file: missing [Interface] or [Peer]", ToastSeverity.ERROR)
                return@launch
            }
            connectWireGuard(account, confText, name)
        }
    }

    fun connectAutoWarp(account: AccountEntity) {
        viewModelScope.launch {
            toastManager.show("Registering/connecting Cloudflare WARP & checking endpoints...", ToastSeverity.INFO)
            val targetCountry = registry.findById(account.regionPresetId)?.countryCode ?: "SG"
            when (val res = tunnelManager.requestAutoWarpConnect(account.id, targetCountry, requireExactRegion = _bootstrapHandshake.value)) {
                is TunnelConnectResult.Reused -> handleWarpState(account, res.state)
                is TunnelConnectResult.Started -> handleWarpState(account, res.state)
                is TunnelConnectResult.Conflict -> Unit
            }
        }
    }

    private suspend fun handleWarpState(account: AccountEntity, st: TunnelState) {
        when (st) {
            is TunnelState.VerifiedConnected -> {
                val matchedPreset = registry.findByCountryCode(st.trace.countryCode).firstOrNull()
                if (matchedPreset != null && matchedPreset.id != account.regionPresetId) {
                    accountDao.upsert(account.copy(regionPresetId = matchedPreset.id))
                }
                toastManager.show(
                    "WARP connected: ${st.trace.countryCode} (${st.trace.colo}) · ${st.rttMs} ms · Spoof aligned",
                    ToastSeverity.SUCCESS,
                )
            }
            is TunnelState.FailedBlocked -> toastManager.show(st.reason, ToastSeverity.ERROR)
            else -> toastManager.show("WARP updating", ToastSeverity.INFO)
        }
    }

    fun resetWarpId(account: AccountEntity) {
        viewModelScope.launch {
            val (plan, _) = planShared(TunnelOperation.RESET_WARP, account)
            if (plan is TunnelMutationPlan.RequiresConfirmation) {
                presentSharedAction(
                    operation = TunnelOperation.RESET_WARP,
                    acting = account,
                    affected = plan.affected,
                    applyAll = {
                        plan.affected.forEach { p -> tunnelManager.resetWarpIdentity(p.accountId) }
                        _warpDeviceTag.value = null
                        toastManager.show("WARP identity reset for shared config", ToastSeverity.INFO)
                    },
                    clone = {
                        bindingStore.cloneConfToSeparateConfig(account.id)
                        tunnelManager.resetWarpIdentity(account.id)
                        _warpDeviceTag.value = null
                        toastManager.show(
                            "WARP identity reset for ${account.displayName} — tap Connect for a fresh key",
                            ToastSeverity.INFO,
                        )
                    },
                )
                return@launch
            }
            tunnelManager.resetWarpIdentity(account.id)
            _warpDeviceTag.value = null
            toastManager.show(
                "WARP identity reset for ${account.displayName} — tap Connect for a fresh key",
                ToastSeverity.INFO,
            )
        }
    }

    fun connectProxy(account: AccountEntity, rawProxy: String) {
        viewModelScope.launch {
            val parsed = when (val p = ProxyUriParser.parse(rawProxy)) {
                is AppResult.Success -> p.value
                is AppResult.Failure -> { toastManager.show(p.error.message, ToastSeverity.ERROR); return@launch }
            }
            val accountId = requireAccountId(account) ?: return@launch
            val secretRef = AccountSecretKeys.proxyCredentialRef(accountId)
            if (!parsed.password.isNullOrEmpty() || !parsed.username.isNullOrEmpty()) {
                secretVault.put(secretRef, "${parsed.username.orEmpty()}:${parsed.password.orEmpty()}")
            }
            val targetCountry = registry.findById(account.regionPresetId)?.countryCode ?: "SG"
            val port = account.assignedSlotIndex?.let { SlotAllocator.portForSlot(it) } ?: 0
            val cfgId = "tun_${account.id}"
            tunnelDao.upsert(TunnelConfigEntity(cfgId, account.id, parsed.kind, targetCountry, _allowAnySupported.value, _killSwitch.value, parsed.host, parsed.port, secretRef = secretRef))
            val res = tunnelManager.startAndVerifyProxy(account.id, ResolvedTunnelConfig(cfgId, account.id, parsed.kind, targetCountry, _allowAnySupported.value, _killSwitch.value, port, upstreamProxy = parsed))
            when (res) {
                is AppResult.Success -> toastManager.show("Verified ${parsed.toRedactedString()} -> ${res.value.proxyRule}", ToastSeverity.SUCCESS)
                is AppResult.Failure -> toastManager.show(res.error.message, ToastSeverity.ERROR)
            }
        }
    }

    fun connectWireGuard(account: AccountEntity, confText: String, fileName: String = _pickedConfName.value ?: "wireguard.conf") {
        if (confText.isBlank()) { toastManager.show("Pick a WireGuard .conf file first", ToastSeverity.WARNING); return }
        viewModelScope.launch {
            val accountId = requireAccountId(account) ?: return@launch
            val (plan, _) = planShared(TunnelOperation.EDIT_CONF, account)
            if (plan is TunnelMutationPlan.RequiresConfirmation) {
                val sharedConfigId = (bindingStore.loadActiveConf(account.id) as? AppResult.Success)?.value?.configId
                presentSharedAction(
                    operation = TunnelOperation.EDIT_CONF,
                    acting = account,
                    affected = plan.affected,
                    applyAll = {
                        val cid = sharedConfigId ?: TunnelConfigIdentity.newConfigId()
                        plan.affected.forEach { p -> bindingStore.saveConf(p.accountId, fileName, confText, configId = cid) }
                        plan.affected.forEach { p -> tunnelManager.stopAccount(p.accountId) }
                        startWireGuardFlow(account, confText, fileName)
                    },
                    clone = {
                        val cloned = bindingStore.cloneConfToSeparateConfig(account.id)
                        val newId = (cloned as? AppResult.Success)?.value?.configId ?: TunnelConfigIdentity.newConfigId()
                        bindingStore.saveConf(account.id, fileName, confText, configId = newId)
                        tunnelManager.stopAccount(account.id)
                        startWireGuardFlow(account, confText, fileName)
                    },
                )
                return@launch
            }
            val saved = bindingStore.saveConf(account.id, fileName, confText)
            if (saved is AppResult.Failure) { toastManager.show(saved.error.message, ToastSeverity.ERROR); return@launch }
            startWireGuardFlow(account, confText, fileName)
        }
    }

    private suspend fun startWireGuardFlow(account: AccountEntity, confText: String, fileName: String) {
        val accountId = requireAccountId(account) ?: return
        val secretRef = AccountSecretKeys.confBindingRef(accountId)
        _pickedConfName.value = fileName.trim().ifEmpty { "wireguard.conf" }
        val targetCountry = registry.findById(account.regionPresetId)?.countryCode ?: "SG"
        val cfgId = "tun_${account.id}"
        tunnelDao.upsert(TunnelConfigEntity(cfgId, account.id, TunnelKind.WIREGUARD, targetCountry, _allowAnySupported.value, _killSwitch.value, secretRef = secretRef))
        when (val res = tunnelManager.requestWireGuardConnect(account.id, confText, fileName, targetCountry, _allowAnySupported.value)) {
            is TunnelConnectResult.Reused -> handleWireGuardState(account, res.state)
            is TunnelConnectResult.Started -> handleWireGuardState(account, res.state)
            is TunnelConnectResult.Conflict -> Unit
        }
    }

    private suspend fun handleWireGuardState(account: AccountEntity, s: TunnelState) {
        when (s) {
            is TunnelState.VerifiedConnected -> {
                val matchedPreset = registry.findByCountryCode(s.trace.countryCode).firstOrNull()
                if (matchedPreset != null && matchedPreset.id != account.regionPresetId) {
                    accountDao.upsert(account.copy(regionPresetId = matchedPreset.id))
                }
                toastManager.show(
                    "WireGuard verified: ${s.trace.countryCode} (${s.rttMs} ms) · Spoof aligned",
                    ToastSeverity.SUCCESS,
                )
            }
            is TunnelState.FailedBlocked -> toastManager.show(s.reason, ToastSeverity.ERROR)
            else -> toastManager.show("WireGuard updating", ToastSeverity.INFO)
        }
    }

    fun disconnect(accountId: String) {
        viewModelScope.launch {
            val account = accountDao.getById(accountId)
            if (account != null) {
                val (plan, _) = planShared(TunnelOperation.DISCONNECT, account)
                if (plan is TunnelMutationPlan.RequiresConfirmation) {
                    presentSharedAction(
                        operation = TunnelOperation.DISCONNECT,
                        acting = account,
                        affected = plan.affected,
                        applyAll = {
                            plan.affected.forEach { p -> tunnelManager.stopAccount(p.accountId) }
                            toastManager.show("Disconnected shared config", ToastSeverity.INFO)
                        },
                        clone = {
                            bindingStore.cloneConfToSeparateConfig(accountId)
                            tunnelManager.stopAccount(accountId)
                            toastManager.show("Disconnected", ToastSeverity.INFO)
                        },
                    )
                    return@launch
                }
            }
            tunnelManager.stopAccount(accountId)
            toastManager.show("Disconnected", ToastSeverity.INFO)
        }
    }

    fun removeConf(account: AccountEntity) {
        viewModelScope.launch {
            val (plan, _) = planShared(TunnelOperation.DELETE_CONF, account)
            if (plan is TunnelMutationPlan.RequiresConfirmation) {
                presentSharedAction(
                    operation = TunnelOperation.DELETE_CONF,
                    acting = account,
                    affected = plan.affected,
                    applyAll = {
                        plan.affected.forEach { p ->
                            bindingStore.clearConf(p.accountId)
                            tunnelManager.stopAccount(p.accountId)
                        }
                        _pickedConfName.value = null
                        toastManager.show("Removed shared .conf", ToastSeverity.INFO)
                    },
                    clone = {
                        bindingStore.cloneConfToSeparateConfig(account.id)
                        bindingStore.clearConf(account.id)
                        tunnelManager.stopAccount(account.id)
                        _pickedConfName.value = null
                        toastManager.show("Removed .conf for ${account.displayName}", ToastSeverity.INFO)
                    },
                )
                return@launch
            }
            bindingStore.clearConf(account.id)
            tunnelManager.stopAccount(account.id)
            _pickedConfName.value = null
            toastManager.show("Removed .conf", ToastSeverity.INFO)
        }
    }

    private fun requireAccountId(account: AccountEntity): String? = when (val checked = AccountSecretKeys.requireAccountUuid(account.id)) {
        is AppResult.Success -> checked.value
        is AppResult.Failure -> {
            toastManager.show(checked.error.message, ToastSeverity.ERROR)
            null
        }
    }
}
