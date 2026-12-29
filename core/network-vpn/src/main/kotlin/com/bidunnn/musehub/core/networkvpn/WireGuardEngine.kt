package com.bidunnn.musehub.core.networkvpn

import android.content.Context
import android.content.Intent
import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

@Singleton
class WireGuardEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val backend: GoBackend by lazy { GoBackend(context) }
    private val _state = MutableStateFlow(Tunnel.State.DOWN)
    val state: StateFlow<Tunnel.State> = _state.asStateFlow()

    private val activeTunnel = object : Tunnel {
        override fun getName(): String = "musehub_wg"
        override fun onStateChange(newState: Tunnel.State) { _state.value = newState }
    }

    fun prepareVpnConsentIntent(): Intent? = GoBackend.VpnService.prepare(context)

    suspend fun startFromConfigText(confText: String): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (prepareVpnConsentIntent() != null) {
            return@withContext AppResult.Failure(AppError.Security("VPN permission consent required"))
        }
        try {
            val cfg = Config.parse(ByteArrayInputStream(confText.toByteArray(Charsets.UTF_8)))
            backend.setState(activeTunnel, Tunnel.State.UP, cfg)
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Failure(AppError.Network("WireGuard start failed: ${e.javaClass.simpleName}"))
        }
    }

    suspend fun stop() = withContext(Dispatchers.IO) {
        try { backend.setState(activeTunnel, Tunnel.State.DOWN, null) } catch (_: Exception) {}
    }
}
