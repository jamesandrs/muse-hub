package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.database.TunnelKind
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Singleton
class TunnelManager @Inject constructor(
    private val wireGuardEngine: WireGuardEngine,
) {
    private val registry = SupportedRegionRegistry.loadBundled()
    private val relays = linkedMapOf<String, LocalProxyRelay>()
    private val endpoints = linkedMapOf<String, LocalProxyEndpoint>()
    private val _states = MutableStateFlow<Map<String, TunnelState>>(emptyMap())
    val states: StateFlow<Map<String, TunnelState>> = _states.asStateFlow()

    private val _lastAuthError = MutableStateFlow<String?>(null)
    val lastAuthError: StateFlow<String?> = _lastAuthError.asStateFlow()

    fun stateFor(accountId: String): TunnelState = _states.value[accountId] ?: TunnelState.Idle
    fun endpointFor(accountId: String): LocalProxyEndpoint? = endpoints[accountId]
    fun prepareVpnConsent() = wireGuardEngine.prepareVpnConsentIntent()

    suspend fun startAndVerifyProxy(
        accountId: String,
        config: ResolvedTunnelConfig,
    ): AppResult<LocalProxyEndpoint> {
        val upstream = config.upstreamProxy ?: return AppResult.Failure(AppError.Validation("Proxy upstream missing"))
        stopAccount(accountId)
        updateState(accountId, TunnelState.Connecting)
        val relay = LocalProxyRelay(
            upstream = upstream,
            requestedPort = config.preferredLocalPort,
            onAuthFailure = { msg -> _lastAuthError.value = msg },
        )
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
        val probe = TraceVerifier.probeThroughLocalProxy(port = ep.port)
        return when (probe) {
            is AppResult.Success -> {
                val evaluated = FailClosedGuard.evaluate(
                    trace = probe.value.first,
                    targetRegionCode = config.targetRegionCode,
                    allowAnySupported = config.allowAnySupportedRegion,
                    registry = registry,
                    rttMs = probe.value.second,
                )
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

    suspend fun startWireGuardAndVerify(
        accountId: String,
        confText: String,
        targetRegionCode: String,
        allowAnySupported: Boolean,
    ): AppResult<TunnelState> {
        updateState(accountId, TunnelState.Connecting)
        return when (val up = wireGuardEngine.startFromConfigText(confText)) {
            is AppResult.Success -> {
                updateState(accountId, TunnelState.Verifying)
                val directTrace = TraceVerifier.probeThroughLocalProxy(port = 0, proxyType = java.net.Proxy.Type.DIRECT)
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
