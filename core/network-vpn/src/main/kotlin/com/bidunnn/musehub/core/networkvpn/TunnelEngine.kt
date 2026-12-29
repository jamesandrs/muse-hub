package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.TunnelKind
import kotlinx.coroutines.flow.StateFlow

data class LocalProxyEndpoint(
    val host: String = "127.0.0.1",
    val port: Int,
) {
    val proxyRule: String get() = "http://$host:$port"
}

data class ResolvedTunnelConfig(
    val configId: String,
    val accountId: String?,
    val kind: TunnelKind,
    val targetRegionCode: String,
    val allowAnySupportedRegion: Boolean,
    val killSwitchEnabled: Boolean,
    val preferredLocalPort: Int = 0,
    val upstreamProxy: ParsedProxy? = null,
    val wireGuardConfigText: String? = null,
)

interface TunnelEngine {
    val state: StateFlow<TunnelState>
    suspend fun start(config: ResolvedTunnelConfig): AppResult<LocalProxyEndpoint>
    suspend fun stop()
    suspend fun probeExit(): AppResult<Pair<ExitTrace, Int>>
}
