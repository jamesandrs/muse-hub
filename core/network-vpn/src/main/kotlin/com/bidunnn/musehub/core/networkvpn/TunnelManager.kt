package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.AccountDao
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.TunnelKind
import java.net.Proxy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface TunnelConnectResult {
    data class Reused(val state: TunnelState) : TunnelConnectResult
    data object Conflict : TunnelConnectResult
    data class Started(val state: TunnelState) : TunnelConnectResult
}

@Singleton
class TunnelManager @Inject constructor(
    private val wireGuardEngine: WireGuardEngine,
    private val warpIdentityManager: WarpIdentityManager,
    private val bindingStore: ProfileNetworkBindingStore,
    private val accountDao: AccountDao,
) {
    private val registry = SupportedRegionRegistry.loadBundled()
    private val relays = linkedMapOf<String, LocalProxyRelay>()
    private val endpoints = linkedMapOf<String, LocalProxyEndpoint>()
    private val _states = MutableStateFlow<Map<String, TunnelState>>(emptyMap())
    val states: StateFlow<Map<String, TunnelState>> = _states.asStateFlow()

    private val _lastAuthError = MutableStateFlow<String?>(null)
    val lastAuthError: StateFlow<String?> = _lastAuthError.asStateFlow()
    private val _activeProxyEndpoint = MutableStateFlow<LocalProxyEndpoint?>(null)
    val activeProxyEndpoint: StateFlow<LocalProxyEndpoint?> = _activeProxyEndpoint.asStateFlow()
    private var activeProxyAccountId: String? = null

    private var activeTunnel: ActiveTunnel? = null
    private var slotModeActive = false
    private val _pendingConflict = MutableStateFlow<TunnelConflict?>(null)
    val pendingConflict: StateFlow<TunnelConflict?> = _pendingConflict.asStateFlow()

    private val candidateWarpEndpoints = listOf(
        "engage.cloudflareclient.com:2408",
        "162.159.192.1:2408",
        "162.159.193.10:500",
        "162.159.195.1:4500",
        "188.114.96.3:2408",
    )

    fun stateFor(accountId: String): TunnelState = _states.value[accountId] ?: TunnelState.Idle
    fun endpointFor(accountId: String): LocalProxyEndpoint? = endpoints[accountId]
    fun prepareVpnConsent() = wireGuardEngine.prepareVpnConsentIntent()

    suspend fun loadProfiles(): List<TunnelProfile> {
        val accounts = accountDao.getAll()
        val ids = accounts.map { it.id }
        val bindings = bindingStore.loadAllConfBindings(ids)
        return accounts.map { account ->
            val binding = bindings[account.id]
            TunnelProfile(
                accountId = account.id,
                displayName = account.displayName,
                configId = binding?.configId,
                configLabel = binding?.fileName,
                regionPresetId = account.regionPresetId,
                slotIndex = account.assignedSlotIndex,
                conflictPolicy = account.vpnConflictPolicy,
            )
        }
    }

    suspend fun requestWireGuardConnect(
        accountId: String,
        confText: String,
        fileName: String,
        targetCountry: String,
        allowAnySupported: Boolean,
    ): TunnelConnectResult {
        val checkedTarget = ExitVerificationGate.validateTarget(targetCountry, registry)
        if (checkedTarget is AppResult.Failure) {
            val blocked = TunnelState.FailedBlocked(targetCountry.trim().uppercase(), null, checkedTarget.error.message)
            updateState(accountId, blocked)
            return TunnelConnectResult.Started(blocked)
        }
        val target = (checkedTarget as AppResult.Success).value
        val profiles = loadProfiles()
        val requestedBase = profiles.firstOrNull { it.accountId == accountId }
            ?: TunnelProfile(accountId, accountId, null, fileName, target, null, com.bidunnn.musehub.core.database.VpnConflictPolicy.ASK_ON_CONFLICT)
        val bindingNow = bindingStore.loadActiveConf(accountId)
        val bindingConfigId = if (bindingNow is AppResult.Success) bindingNow.value?.configId else null
        val requested = requestedBase.copy(configId = bindingConfigId ?: requestedBase.configId)
        val plan = VpnTunnelCoordinator.planConnect(requested, profiles, activeTunnel, VpnTunnelMode.SINGLE_VPN_SERVICE)
        return when (plan) {
            is TunnelConnectPlan.ReuseActive -> {
                attachSubscriber(accountId)
                val state = activeTunnel?.subscribers?.firstNotNullOfOrNull { s -> _states.value[s] } ?: TunnelState.Idle
                updateState(accountId, state)
                TunnelConnectResult.Reused(state)
            }
            is TunnelConnectPlan.Conflict -> {
                _pendingConflict.value = plan.conflict
                TunnelConnectResult.Conflict
            }
            is TunnelConnectPlan.StartTunnel -> {
                if (plan.replacesActive) {
                    val oldReason = "Tunnel switched to ${requested.displayName} — fail-closed, 0 B leaked"
                    activeTunnel?.subscribers?.minus(plan.subscribers)?.forEach { old ->
                        val expected = activeTunnel?.regionPresetId?.let { rid ->
                            registry.findById(rid)?.countryCode ?: rid
                        } ?: target
                        updateState(old, TunnelState.FailedBlocked(expected.uppercase(), null, oldReason))
                    }
                    wireGuardEngine.stop()
                    activeTunnel = null
                    clearActiveProxyOverride()
                }
                startWireGuardGroup(plan, accountId, confText, target, allowAnySupported)
            }
            is TunnelConnectPlan.SlotLoopback -> {
                slotModeActive = true
                TunnelConnectResult.Started(TunnelState.Idle)
            }
        }
    }

    private suspend fun failCloseReplaced(plan: TunnelConnectPlan.StartTunnel, requestedDisplayName: String, target: String) {
        if (!plan.replacesActive) return
        val oldReason = "Tunnel switched to $requestedDisplayName — fail-closed, 0 B leaked"
        activeTunnel?.subscribers?.minus(plan.subscribers)?.forEach { old ->
            val expected = activeTunnel?.regionPresetId?.let { rid -> registry.findById(rid)?.countryCode ?: rid } ?: target
            updateState(old, TunnelState.FailedBlocked(expected.uppercase(), null, oldReason))
        }
        wireGuardEngine.stop()
        activeTunnel = null
        clearActiveProxyOverride()
    }

    private suspend fun startWireGuardGroup(
        plan: TunnelConnectPlan.StartTunnel,
        accountId: String,
        confText: String,
        target: String,
        allowAnySupported: Boolean,
    ): TunnelConnectResult {
        clearActiveProxyOverride()
        updateState(accountId, TunnelState.Connecting)
        plan.subscribers.forEach { updateState(it, TunnelState.Connecting) }
        return when (val up = wireGuardEngine.startFromConfigText(confText)) {
            is AppResult.Failure -> {
                plan.subscribers.forEach { updateState(it, TunnelState.FailedBlocked(target, null, up.error.message)) }
                TunnelConnectResult.Started(TunnelState.FailedBlocked(target, null, up.error.message))
            }
            is AppResult.Success -> {
                plan.subscribers.forEach { updateState(it, TunnelState.Verifying) }
                delay(1_500L)
                val next = ExitVerificationGate.verifyWithRetry(
                    targetCountry = target,
                    allowAnySupported = allowAnySupported,
                    registry = registry,
                    probe = { TraceVerifier.probeThroughLocalProxy(port = 0, proxyType = Proxy.Type.DIRECT) },
                    onState = { s -> plan.subscribers.forEach { updateState(it, s) } },
                )
                plan.subscribers.forEach { updateState(it, next) }
                if (next is TunnelState.VerifiedConnected) {
                    activeTunnel = ActiveTunnel(plan.configId, plan.regionPresetId, plan.subscribers)
                }
                TunnelConnectResult.Started(next)
            }
        }
    }

    private suspend fun attachSubscriber(accountId: String) {
        val current = activeTunnel ?: return
        activeTunnel = current.copy(subscribers = current.subscribers + accountId)
    }

    suspend fun requestProxyConnect(accountId: String, config: ResolvedTunnelConfig): TunnelConnectResult {
        val profiles = loadProfiles()
        val requested = profiles.firstOrNull { it.accountId == accountId }
            ?: TunnelProfile(accountId, accountId, null, null, config.targetRegionCode, null, com.bidunnn.musehub.core.database.VpnConflictPolicy.ASK_ON_CONFLICT)
        val plan = VpnTunnelCoordinator.planConnect(requested, profiles, activeTunnel, VpnTunnelMode.SINGLE_VPN_SERVICE)
        return when (plan) {
            is TunnelConnectPlan.ReuseActive -> {
                attachSubscriber(accountId)
                val state = activeTunnel?.subscribers?.firstNotNullOfOrNull { s -> _states.value[s] } ?: TunnelState.Idle
                updateState(accountId, state)
                TunnelConnectResult.Reused(state)
            }
            is TunnelConnectPlan.Conflict -> {
                _pendingConflict.value = plan.conflict
                TunnelConnectResult.Conflict
            }
            is TunnelConnectPlan.StartTunnel -> TunnelConnectResult.Started(TunnelState.Idle)
            is TunnelConnectPlan.SlotLoopback -> {
                slotModeActive = true
                TunnelConnectResult.Started(TunnelState.Idle)
            }
        }
    }

    suspend fun requestAutoWarpConnect(accountId: String, targetCountry: String, requireExactRegion: Boolean = false): TunnelConnectResult {
        val checkedTarget = ExitVerificationGate.validateTarget(targetCountry, registry)
        if (checkedTarget is AppResult.Failure) {
            val blocked = TunnelState.FailedBlocked(targetCountry.trim().uppercase(), null, checkedTarget.error.message)
            updateState(accountId, blocked)
            return TunnelConnectResult.Started(blocked)
        }
        val target = (checkedTarget as AppResult.Success).value
        val profiles = loadProfiles()
        val requested = profiles.firstOrNull { it.accountId == accountId }
            ?: TunnelProfile(accountId, accountId, "warp:$accountId", null, target, null, com.bidunnn.musehub.core.database.VpnConflictPolicy.ASK_ON_CONFLICT)
        val plan = VpnTunnelCoordinator.planConnect(requested, profiles, activeTunnel, VpnTunnelMode.SINGLE_VPN_SERVICE)
        return when (plan) {
            is TunnelConnectPlan.ReuseActive -> {
                attachSubscriber(accountId)
                val state = activeTunnel?.subscribers?.firstNotNullOfOrNull { s -> _states.value[s] } ?: TunnelState.Idle
                updateState(accountId, state)
                TunnelConnectResult.Reused(state)
            }
            is TunnelConnectPlan.Conflict -> {
                _pendingConflict.value = plan.conflict
                TunnelConnectResult.Conflict
            }
            is TunnelConnectPlan.StartTunnel -> {
                failCloseReplaced(plan, requested.displayName, target)
                startWarpGroup(plan, accountId, target, requireExactRegion)
            }
            is TunnelConnectPlan.SlotLoopback -> {
                slotModeActive = true
                TunnelConnectResult.Started(TunnelState.Idle)
            }
        }
    }

    private suspend fun startWarpGroup(
        plan: TunnelConnectPlan.StartTunnel,
        accountId: String,
        target: String,
        requireExactRegion: Boolean,
    ): TunnelConnectResult {
        clearActiveProxyOverride()
        if (prepareVpnConsent() != null) {
            return TunnelConnectResult.Started(TunnelState.FailedBlocked(target, null, "VPN permission consent required"))
        }
        updateState(accountId, TunnelState.Connecting)
        plan.subscribers.forEach { updateState(it, TunnelState.Connecting) }
        val reg = loadOrRegisterWarp(accountId) ?: return TunnelConnectResult.Started(
            TunnelState.FailedBlocked(target, null, "Could not register free Cloudflare WARP account"),
        ).also { plan.subscribers.forEach { s -> updateState(s, TunnelState.FailedBlocked(target, null, "Could not register free Cloudflare WARP account")) } }
        var endpointAttempt = 0
        val evaluated = ExitVerificationGate.verifyWithRetry(
            targetCountry = target,
            allowAnySupported = !requireExactRegion,
            registry = registry,
            stallTimeoutMs = 9_000L,
            probe = {
                val ep = candidateWarpEndpoints[endpointAttempt % candidateWarpEndpoints.size]
                endpointAttempt++
                val conf = reg.copy(endpoint = ep).toWgQuickConfig()
                when (val up = wireGuardEngine.startFromConfigText(conf)) {
                    is AppResult.Failure -> AppResult.Failure(up.error)
                    is AppResult.Success -> {
                        plan.subscribers.forEach { updateState(it, TunnelState.Verifying) }
                        delay(1_500L)
                        TraceVerifier.probeThroughLocalProxy(port = 0, proxyType = Proxy.Type.DIRECT, timeoutMs = 6_000)
                    }
                }
            },
            onState = { s -> plan.subscribers.forEach { updateState(it, s) } },
        )
        plan.subscribers.forEach { updateState(it, evaluated) }
        if (evaluated is TunnelState.VerifiedConnected) {
            activeTunnel = ActiveTunnel(plan.configId, plan.regionPresetId, plan.subscribers)
        }
        return TunnelConnectResult.Started(evaluated)
    }

    suspend fun resolveConflict(decision: TunnelConflictDecision) {
        val conflict = _pendingConflict.value ?: return
        val profiles = loadProfiles()
        val requested = profiles.firstOrNull { it.accountId == conflict.requestedAccountId } ?: return
        val active = activeTunnel ?: return
        val resolved = VpnTunnelCoordinator.planDecision(decision, conflict, requested, profiles, active)
        _pendingConflict.value = null
        when (resolved) {
            is TunnelDecision.Switch -> {
                resolved.oldSubscribers.forEach { old ->
                    val expected = active.regionPresetId.let { rid -> registry.findById(rid)?.countryCode ?: rid }
                    updateState(old, TunnelState.FailedBlocked(expected.uppercase(), null, resolved.oldReason))
                }
                wireGuardEngine.stop()
                activeTunnel = null
                clearActiveProxyOverride()
                val binding = bindingStore.loadActiveConf(conflict.requestedAccountId)
                val bindingValue = if (binding is AppResult.Success) binding.value else null
                val confText = bindingValue?.confText
                if (confText != null) {
                    val started = requestWireGuardConnect(
                        conflict.requestedAccountId, confText, bindingValue?.fileName ?: "wireguard.conf",
                        conflict.requestedRegionPresetId, allowAnySupported = false,
                    )
                    if (started is TunnelConnectResult.Started && started.state is TunnelState.VerifiedConnected) {
                        resolved.newSubscribers.forEach { updateState(it, started.state) }
                        activeTunnel = ActiveTunnel(resolved.newConfigId, resolved.newRegionPresetId, resolved.newSubscribers)
                    }
                } else {
                    val started = requestAutoWarpConnect(
                        conflict.requestedAccountId,
                        conflict.requestedRegionPresetId,
                        requireExactRegion = true,
                    )
                    if (started is TunnelConnectResult.Started && started.state is TunnelState.VerifiedConnected) {
                        resolved.newSubscribers.forEach { updateState(it, started.state) }
                        activeTunnel = ActiveTunnel(resolved.newConfigId, resolved.newRegionPresetId, resolved.newSubscribers)
                    }
                }
            }
            is TunnelDecision.Share -> {
                val activeBinding = active.subscribers.firstNotNullOfOrNull { s ->
                    val b = bindingStore.loadActiveConf(s)
                    if (b is AppResult.Success) b.value else null
                }
                if (activeBinding != null) {
                    bindingStore.saveConf(conflict.requestedAccountId, activeBinding.fileName, activeBinding.confText, configId = active.configId)
                }
                val account = accountDao.getById(conflict.requestedAccountId)
                if (account != null && account.regionPresetId != active.regionPresetId) {
                    accountDao.upsert(account.copy(regionPresetId = active.regionPresetId))
                }
                val shared = _states.value.values.filterIsInstance<TunnelState.VerifiedConnected>().firstOrNull()
                if (shared != null) updateState(conflict.requestedAccountId, shared)
                attachSubscriber(conflict.requestedAccountId)
            }
            is TunnelDecision.KeepActive -> {
                val expected = active.regionPresetId.let { rid -> registry.findById(rid)?.countryCode ?: rid }
                updateState(conflict.requestedAccountId, TunnelState.FailedBlocked(expected.uppercase(), null, resolved.reason))
            }
            is TunnelDecision.Cancel -> Unit
        }
    }

    fun dismissConflict() {
        _pendingConflict.value = null
    }

    suspend fun resetWarpIdentity(accountId: String) {
        warpIdentityManager.resetIdentity(accountId)
    }

    suspend fun restoreActiveConf(
        accountId: String,
        targetRegionCode: String,
        allowAnySupported: Boolean,
    ): AppResult<TunnelState?> {
        val binding = when (val loaded = bindingStore.loadActiveConf(accountId)) {
            is AppResult.Failure -> return loaded
            is AppResult.Success -> loaded.value ?: return AppResult.Success(null)
        }
        return when (val started = requestWireGuardConnect(accountId, binding.confText, binding.fileName, targetRegionCode, allowAnySupported)) {
            is TunnelConnectResult.Reused -> AppResult.Success(started.state)
            is TunnelConnectResult.Started -> AppResult.Success(started.state)
            is TunnelConnectResult.Conflict -> AppResult.Failure(AppError.Network("Tunnel conflict requires review"))
        }
    }

    suspend fun retryTunnel(
        accountId: String,
        targetCountry: String,
        allowAnySupported: Boolean,
    ): AppResult<TunnelState> {
        val target = when (val checked = ExitVerificationGate.validateTarget(targetCountry, registry)) {
            is AppResult.Failure -> {
                val blocked = TunnelState.FailedBlocked(targetCountry.trim().uppercase(), null, checked.error.message)
                updateState(accountId, blocked)
                return AppResult.Success(blocked)
            }
            is AppResult.Success -> checked.value
        }
        val binding = when (val loaded = bindingStore.loadActiveConf(accountId)) {
            is AppResult.Failure -> return loaded
            is AppResult.Success -> loaded.value
        }
        if (binding != null) {
            val result = requestWireGuardConnect(accountId, binding.confText, binding.fileName, target, allowAnySupported)
            return when (result) {
                is TunnelConnectResult.Reused -> AppResult.Success(result.state)
                is TunnelConnectResult.Started -> AppResult.Success(result.state)
                is TunnelConnectResult.Conflict -> AppResult.Failure(AppError.Network("Tunnel conflict requires review"))
            }
        }
        if (warpIdentityManager.loadRegistration(accountId) != null) {
            val result = requestAutoWarpConnect(accountId, target, requireExactRegion = !allowAnySupported)
            return when (result) {
                is TunnelConnectResult.Reused -> AppResult.Success(result.state)
                is TunnelConnectResult.Started -> AppResult.Success(result.state)
                is TunnelConnectResult.Conflict -> AppResult.Failure(AppError.Network("Tunnel conflict requires review"))
            }
        }
        val blocked = TunnelState.FailedBlocked(target, null, "No saved .conf or WARP identity to retry")
        updateState(accountId, blocked)
        return AppResult.Success(blocked)
    }

    private suspend fun loadOrRegisterWarp(accountId: String): WarpRegistration? {
        warpIdentityManager.loadRegistration(accountId)?.let { return it }
        return when (val fresh = WarpAutoRegistrar.registerFreeAccount()) {
            is AppResult.Success -> fresh.value.also { warpIdentityManager.saveRegistration(accountId, it) }
            is AppResult.Failure -> null
        }
    }

    suspend fun startAndVerifyProxy(accountId: String, config: ResolvedTunnelConfig): AppResult<LocalProxyEndpoint> {
        val upstream = config.upstreamProxy ?: return AppResult.Failure(AppError.Validation("Proxy upstream missing"))
        val target = when (val checked = ExitVerificationGate.validateTarget(config.targetRegionCode, registry)) {
            is AppResult.Failure -> {
                updateState(accountId, TunnelState.FailedBlocked(config.targetRegionCode.trim().uppercase(), null, checked.error.message))
                return checked
            }
            is AppResult.Success -> checked.value
        }
        stopAccount(accountId)
        updateState(accountId, TunnelState.Connecting)
        val relay = LocalProxyRelay(upstream = upstream, requestedPort = config.preferredLocalPort, onAuthFailure = { _lastAuthError.value = it })
        val ep = when (val started = relay.start()) {
            is AppResult.Success -> started.value
            is AppResult.Failure -> {
                updateState(accountId, TunnelState.FailedBlocked(target, null, started.error.message))
                return started
            }
        }
        relays[accountId] = relay
        endpoints[accountId] = ep
        updateState(accountId, TunnelState.Verifying)
        val evaluated = ExitVerificationGate.verifyWithRetry(
            targetCountry = target,
            allowAnySupported = config.allowAnySupportedRegion,
            registry = registry,
            probe = { TraceVerifier.probeThroughLocalProxy(port = ep.port) },
            onState = { updateState(accountId, it) },
        )
        val authFailure = _lastAuthError.value
        val finalState = if (evaluated is TunnelState.FailedBlocked && authFailure != null) {
            TunnelState.FailedBlocked(evaluated.expectedRegion, evaluated.detectedRegion, authFailure)
        } else {
            evaluated
        }
        updateState(accountId, finalState)
        return if (finalState is TunnelState.VerifiedConnected) {
            _activeProxyEndpoint.value = ep
            activeProxyAccountId = accountId
            AppResult.Success(ep)
        } else {
            AppResult.Failure(AppError.Network((finalState as TunnelState.FailedBlocked).reason))
        }
    }

    suspend fun startWireGuardAndVerify(accountId: String, confText: String, targetRegionCode: String, allowAnySupported: Boolean): AppResult<TunnelState> {
        val result = requestWireGuardConnect(accountId, confText, "wireguard.conf", targetRegionCode, allowAnySupported)
        return when (result) {
            is TunnelConnectResult.Reused -> AppResult.Success(result.state)
            is TunnelConnectResult.Started -> AppResult.Success(result.state)
            is TunnelConnectResult.Conflict -> AppResult.Failure(AppError.Network("Tunnel conflict requires review"))
        }
    }

    suspend fun autoConnectWarp(
        accountId: String,
        preferredRegionCode: String,
        requireExactRegion: Boolean = false,
    ): AppResult<TunnelState> {
        val result = requestAutoWarpConnect(accountId, preferredRegionCode, requireExactRegion)
        return when (result) {
            is TunnelConnectResult.Reused -> AppResult.Success(result.state)
            is TunnelConnectResult.Started -> AppResult.Success(result.state)
            is TunnelConnectResult.Conflict -> AppResult.Failure(AppError.Network("Tunnel conflict requires review"))
        }
    }

    private fun clearActiveProxyOverride() {
        activeProxyAccountId?.let { id ->
            relays.remove(id)?.close()
            endpoints.remove(id)
        }
        _activeProxyEndpoint.value = null
        activeProxyAccountId = null
    }

    suspend fun stopAccount(accountId: String) {
        relays.remove(accountId)?.close()
        endpoints.remove(accountId)
        _lastAuthError.value = null
        updateState(accountId, TunnelState.Idle)
        if (activeProxyAccountId == accountId) {
            _activeProxyEndpoint.value = null
            activeProxyAccountId = null
        }
        val active = activeTunnel
        if (active != null && accountId in active.subscribers) {
            val remaining = active.subscribers - accountId
            if (remaining.isNotEmpty()) {
                activeTunnel = active.copy(subscribers = remaining)
            } else {
                wireGuardEngine.stop()
                activeTunnel = null
                active.subscribers.forEach { updateState(it, TunnelState.Idle) }
            }
        }
    }

    private fun updateState(accountId: String, state: TunnelState) {
        _states.value = _states.value.toMutableMap().apply { put(accountId, state) }
    }

    companion object {
        fun isProxyKind(kind: TunnelKind): Boolean = kind in setOf(TunnelKind.SOCKS5, TunnelKind.HTTP, TunnelKind.HTTPS)
    }
}
