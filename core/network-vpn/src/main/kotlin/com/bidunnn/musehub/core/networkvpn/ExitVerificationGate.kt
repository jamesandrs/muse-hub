package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

object ExitVerificationGate {
    private val countryCodeRegex = Regex("^[A-Z]{2}$")

    fun validateTarget(countryCode: String, registry: SupportedRegionRegistry): AppResult<String> {
        val normalized = countryCode.trim().uppercase()
        if (!countryCodeRegex.matches(normalized)) {
            return AppResult.Failure(AppError.Validation("Target region must be a 2-letter country code"))
        }
        if (!registry.isSupportedCountry(normalized)) {
            return AppResult.Failure(AppError.Validation("Target region $normalized is not Muse-supported"))
        }
        return AppResult.Success(normalized)
    }

    fun verify(
        trace: ExitTrace,
        targetCountry: String,
        allowAnySupported: Boolean,
        registry: SupportedRegionRegistry,
        rttMs: Int = 0,
    ): TunnelState = FailClosedGuard.evaluate(trace, targetCountry, allowAnySupported, registry, rttMs)

    suspend fun verifyWithRetry(
        targetCountry: String,
        allowAnySupported: Boolean,
        registry: SupportedRegionRegistry,
        maxRetries: Int = 3,
        stallTimeoutMs: Long = 8_000L,
        delayMs: suspend (Long) -> Unit = { delay(it) },
        probe: suspend () -> AppResult<Pair<ExitTrace, Int>>,
        onState: (TunnelState) -> Unit = {},
    ): TunnelState {
        val target = when (val checked = validateTarget(targetCountry, registry)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> {
                val blocked = TunnelState.FailedBlocked(
                    expectedRegion = targetCountry.trim().uppercase(),
                    detectedRegion = null,
                    reason = checked.error.message,
                )
                onState(blocked)
                return blocked
            }
        }

        val retries = maxRetries.coerceIn(0, 3)
        var lastReason = "VPN off: trace probe did not run"
        for (attempt in 0..retries) {
            onState(if (attempt == 0) TunnelState.Connecting else TunnelState.Verifying)
            val probed = withTimeoutOrNull(stallTimeoutMs) { probe() }
                ?: AppResult.Failure(AppError.Network("Trace probe timed out (stall detected)"))
            when (probed) {
                is AppResult.Success -> {
                    val (trace, rttMs) = probed.value
                    val evaluated = verify(trace, target, allowAnySupported, registry, rttMs)
                    onState(evaluated)
                    if (evaluated is TunnelState.VerifiedConnected) return evaluated
                    lastReason = (evaluated as TunnelState.FailedBlocked).reason
                }
                is AppResult.Failure -> lastReason = probed.error.message
            }
            if (attempt < retries) {
                val backoff = FailClosedGuard.retryDelayMs(attempt + 1) ?: break
                delayMs(backoff)
            }
        }
        val blocked = TunnelState.FailedBlocked(target, null, lastReason)
        onState(blocked)
        return blocked
    }
}
