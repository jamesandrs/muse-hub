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
        val target = when (val checked = ExitVerificationGate.validateTarget(preferredRegionCode, registry)) {
            is AppResult.Failure -> {
                updateState(accountId, TunnelState.FailedBlocked(preferredRegionCode.trim().uppercase(), null, checked.error.message))
                return checked
            }
            is AppResult.Success -> checked.value
        }
        if (prepareVpnConsent() != null) {
            return AppResult.Failure(AppError.Security("VPN permission consent required"))
        }
        updateState(accountId, TunnelState.Connecting)
        val reg = loadOrRegisterWarp(accountId) ?: return AppResult.Failure(
            AppError.Network("Could not register free Cloudflare WARP account"),
        ).also { updateState(accountId, TunnelState.FailedBlocked(target, null, it.error.message)) }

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
            val evaluated = ExitVerificationGate.verifyWithRetry(
                targetCountry = target,
                allowAnySupported = !requireExactRegion,
                registry = registry,
                maxRetries = 0,
                stallTimeoutMs = 6_000L,
                probe = { TraceVerifier.probeThroughLocalProxy(port = 0, proxyType = Proxy.Type.DIRECT, timeoutMs = 6_000) },
                onState = { updateState(accountId, it) },
            )
            when (evaluated) {
                is TunnelState.VerifiedConnected -> return AppResult.Success(evaluated)
                is TunnelState.FailedBlocked -> {
                    lastBlocked = evaluated
                    lastTraceErr = evaluated.reason
                }
                else -> Unit
            }
        }
        val finalBlocked = lastBlocked ?: TunnelState.FailedBlocked(
            target, null, lastTraceErr ?: "WARP could not verify trace on any Cloudflare endpoint",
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
            return startWireGuardAndVerify(accountId, binding.confText, target, allowAnySupported)
        }
        if (warpIdentityManager.loadRegistration(accountId) != null) {
            return autoConnectWarp(accountId, target, requireExactRegion = !allowAnySupported)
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
            AppResult.Success(ep)
        } else {
            AppResult.Failure(AppError.Network((finalState as TunnelState.FailedBlocked).reason))
        }
    }

    suspend fun startWireGuardAndVerify(accountId: String, confText: String, targetRegionCode: String, allowAnySupported: Boolean): AppResult<TunnelState> {
        val target = when (val checked = ExitVerificationGate.validateTarget(targetRegionCode, registry)) {
            is AppResult.Failure -> {
                updateState(accountId, TunnelState.FailedBlocked(targetRegionCode.trim().uppercase(), null, checked.error.message))
                return checked
            }
            is AppResult.Success -> checked.value
        }
        updateState(accountId, TunnelState.Connecting)
        return when (val up = wireGuardEngine.startFromConfigText(confText)) {
            is AppResult.Success -> {
                updateState(accountId, TunnelState.Verifying)
                delay(1_500L)
                val next = ExitVerificationGate.verifyWithRetry(
                    targetCountry = target,
                    allowAnySupported = allowAnySupported,
                    registry = registry,
                    probe = { TraceVerifier.probeThroughLocalProxy(port = 0, proxyType = Proxy.Type.DIRECT) },
                    onState = { updateState(accountId, it) },
                )
                updateState(accountId, next)
                AppResult.Success(next)
            }
            is AppResult.Failure -> {
                updateState(accountId, TunnelState.FailedBlocked(target, null, up.error.message))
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
