package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.TunnelKind
import java.net.Proxy
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Singleton
class TunnelManager @Inject constructor(
    private val wireGuardEngine: WireGuardEngine,
    private val warpIdentityManager: WarpIdentityManager,
    private val bindingStore: ProfileNetworkBindingStore,
) {
    private val registry = SupportedRegionRegistry.loadBundled()
    private val relays = linkedMapOf<String, LocalProxyRelay>()
    private val endpoints = linkedMapOf<String, LocalProxyEndpoint>()
    private val _states = MutableStateFlow<Map<String, TunnelState>>(emptyMap())
    val states: StateFlow<Map<String, TunnelState>> = _states.asStateFlow()

    private val _lastAuthError = MutableStateFlow<String?>(null)
    val lastAuthError: StateFlow<String?> = _lastAuthError.asStateFlow()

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

    suspend fun autoConnectWarp(
        accountId: String,
        preferredRegionCode: String,
        requireExactRegion: Boolean = false,
    ): AppResult<TunnelState> {
        if (prepareVpnConsent() != null) {
            return AppResult.Failure(AppError.Security("VPN permission consent required"))
        }
        updateState(accountId, TunnelState.Connecting)
        val reg = loadOrRegisterWarp(accountId) ?: return AppResult.Failure(
            AppError.Network("Could not register free Cloudflare WARP account"),
        ).also { updateState(accountId, TunnelState.FailedBlocked(preferredRegionCode, null, it.error.message)) }

        var lastSupported: TunnelState.VerifiedConnected? = null
        var lastBlocked: TunnelState.FailedBlocked? = null
        var lastTraceErr: String? = null

        for (ep in candidateWarpEndpoints) {
            val conf = reg.copy(endpoint = ep).toWgQuickConfig()
            val up = wireGuardEngine.startFromConfigText(conf)
            if (up is AppResult.Failure) {
                lastTraceErr = up.error.message
                continue
            }
            updateState(accountId, TunnelState.Verifying)
            delay(1_500L)
            when (val probe = TraceVerifier.probeThroughLocalProxy(port = 0, proxyType = Proxy.Type.DIRECT, timeoutMs = 6_000)) {
                is AppResult.Success -> {
                    val (trace, rttMs) = probe.value
                    val exact = trace.countryCode.equals(preferredRegionCode, ignoreCase = true)
                    val supported = registry.isSupportedCountry(trace.countryCode)
                    if (exact || (!requireExactRegion && supported)) {
                        val ok = TunnelState.VerifiedConnected(trace, rttMs)
                        updateState(accountId, ok)
                        return AppResult.Success(ok)
                    }
                    if (supported && lastSupported == null) {
                        lastSupported = TunnelState.VerifiedConnected(trace, rttMs)
                    }
                    val msg = if (supported) {
                        "WARP exited in ${trace.countryCode} (${trace.colo}), expected $preferredRegionCode"
                    } else {
                        "WARP exited in ${trace.countryCode} (${trace.colo}) — not a Muse-supported country on this ISP. Use a SG/US/JP proxy or WireGuard .conf."
                    }
                    lastBlocked = TunnelState.FailedBlocked(preferredRegionCode, trace.countryCode, msg)
                }
                is AppResult.Failure -> lastTraceErr = probe.error.message
            }
        }
        if (lastSupported != null && !requireExactRegion) {
            updateState(accountId, lastSupported)
            return AppResult.Success(lastSupported)
        }
        val finalBlocked = lastBlocked ?: TunnelState.FailedBlocked(
            preferredRegionCode, null, lastTraceErr ?: "WARP could not verify trace on any Cloudflare endpoint",
        )
        updateState(accountId, finalBlocked)
        return AppResult.Success(finalBlocked)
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
        return when (val started = startWireGuardAndVerify(accountId, binding.confText, targetRegionCode, allowAnySupported)) {
            is AppResult.Success -> AppResult.Success(started.value)
            is AppResult.Failure -> started
        }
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
        stopAccount(accountId)
        updateState(accountId, TunnelState.Connecting)
        val relay = LocalProxyRelay(upstream = upstream, requestedPort = config.preferredLocalPort, onAuthFailure = { _lastAuthError.value = it })
        val ep = when (val started = relay.start()) {
            is AppResult.Success -> started.value
            is AppResult.Failure -> {
                updateState(accountId, TunnelState.FailedBlocked(config.targetRegionCode, null, started.error.message))
                return started
            }
        }
        relays[accountId] = relay
        endpoints[accountId] = ep
        updateState(accountId, TunnelState.Verifying)
        return when (val probe = TraceVerifier.probeThroughLocalProxy(port = ep.port)) {
            is AppResult.Success -> {
                val evaluated = FailClosedGuard.evaluate(probe.value.first, config.targetRegionCode, config.allowAnySupportedRegion, registry, probe.value.second)
                updateState(accountId, evaluated)
                if (evaluated is TunnelState.VerifiedConnected) AppResult.Success(ep)
                else AppResult.Failure(AppError.Network((evaluated as TunnelState.FailedBlocked).reason))
            }
            is AppResult.Failure -> {
                val reason = _lastAuthError.value ?: probe.error.message
                updateState(accountId, TunnelState.FailedBlocked(config.targetRegionCode, null, reason))
                probe
            }
        }
    }

    suspend fun startWireGuardAndVerify(accountId: String, confText: String, targetRegionCode: String, allowAnySupported: Boolean): AppResult<TunnelState> {
        updateState(accountId, TunnelState.Connecting)
        return when (val up = wireGuardEngine.startFromConfigText(confText)) {
            is AppResult.Success -> {
                updateState(accountId, TunnelState.Verifying)
                delay(1_500L)
                val directTrace = TraceVerifier.probeThroughLocalProxy(port = 0, proxyType = Proxy.Type.DIRECT)
                val next = when (directTrace) {
                    is AppResult.Success -> FailClosedGuard.evaluate(directTrace.value.first, targetRegionCode, allowAnySupported, registry, directTrace.value.second)
                    is AppResult.Failure -> TunnelState.FailedBlocked(targetRegionCode, null, directTrace.error.message)
                }
                updateState(accountId, next)
                AppResult.Success(next)
            }
            is AppResult.Failure -> {
                updateState(accountId, TunnelState.FailedBlocked(targetRegionCode, null, up.error.message))
                up
            }
        }
    }

    suspend fun stopAllWireGuard() { wireGuardEngine.stop() }

    fun stopAccount(accountId: String) {
        relays.remove(accountId)?.close()
        endpoints.remove(accountId)
        _lastAuthError.value = null
        updateState(accountId, TunnelState.Idle)
    }

    private fun updateState(accountId: String, state: TunnelState) {
        _states.value = _states.value.toMutableMap().apply { put(accountId, state) }
    }

    companion object {
        fun isProxyKind(kind: TunnelKind): Boolean = kind in setOf(TunnelKind.SOCKS5, TunnelKind.HTTP, TunnelKind.HTTPS)
    }
}
