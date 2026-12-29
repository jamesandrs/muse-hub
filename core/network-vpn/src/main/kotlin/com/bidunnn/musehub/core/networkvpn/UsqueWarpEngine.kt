package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class UsqueWarpEngine(
    private val identityManager: WarpIdentityManager,
    private val nativeLibraryDir: File? = null,
) : TunnelEngine {
    private val _state = MutableStateFlow<TunnelState>(TunnelState.Idle)
    override val state: StateFlow<TunnelState> = _state.asStateFlow()

    fun isNativeEngineAvailable(): Boolean {
        val bin = nativeLibraryDir?.let { File(it, "libusque.so") } ?: return false
        return bin.exists() && bin.canExecute()
    }

    override suspend fun start(config: ResolvedTunnelConfig): AppResult<LocalProxyEndpoint> {
        if (!isNativeEngineAvailable()) {
            val msg = "Built-in usque WARP binary (libusque.so) is not bundled in this build. Run the build-usque-native.yml CI workflow to attach it."
            _state.value = TunnelState.FailedBlocked(config.targetRegionCode, null, msg)
            return AppResult.Failure(AppError.Unsupported(msg))
        }
        return AppResult.Failure(AppError.Unsupported("Native usque launcher wiring activates once libusque.so artifact is attached"))
    }

    override suspend fun stop() {
        _state.value = TunnelState.Idle
    }

    override suspend fun probeExit(): AppResult<Pair<ExitTrace, Int>> =
        AppResult.Failure(AppError.Unsupported("WARP probe unavailable without active libusque.so"))

    suspend fun resetAccountIdentity(accountId: String): AppResult<Unit> =
        identityManager.resetIdentity(accountId)
}
