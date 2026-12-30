package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.SupportedRegionRegistry

sealed interface TunnelState {
    val blocksWebViewEgress: Boolean

    data object Idle : TunnelState { override val blocksWebViewEgress = true }
    data object Connecting : TunnelState { override val blocksWebViewEgress = true }
    data object Verifying : TunnelState { override val blocksWebViewEgress = true }
    data class VerifiedConnected(val trace: ExitTrace, val rttMs: Int) : TunnelState {
        override val blocksWebViewEgress = false
    }
    data class FailedBlocked(val expectedRegion: String, val detectedRegion: String?, val reason: String) : TunnelState {
        override val blocksWebViewEgress = true
    }
}

object FailClosedGuard {
    private val retryScheduleMs = longArrayOf(1_200L, 3_000L, 6_500L)

    fun evaluate(
        trace: ExitTrace,
        targetRegionCode: String,
        allowAnySupported: Boolean,
        registry: SupportedRegionRegistry,
        rttMs: Int = 0,
    ): TunnelState {
        val target = targetRegionCode.trim().uppercase()
        val detected = trace.countryCode.trim().uppercase()
        if (!target.matches(Regex("[A-Z]{2}")) || !registry.isSupportedCountry(target)) {
            return TunnelState.FailedBlocked(target, detected, "Target region $target is not Muse-supported")
        }
        val exactMatch = detected == target
        val supportedAnyMatch = allowAnySupported && registry.isSupportedCountry(detected)
        return if (exactMatch || supportedAnyMatch) {
            TunnelState.VerifiedConnected(trace, rttMs)
        } else {
            val reason = if (allowAnySupported) {
                "Detected $detected is not in Muse-supported regions"
            } else {
                "Country mismatch: expected $target, detected $detected"
            }
            TunnelState.FailedBlocked(target, detected, reason)
        }
    }

    fun retryDelayMs(attempt: Int): Long? {
        val idx = attempt - 1
        return if (idx in retryScheduleMs.indices) retryScheduleMs[idx] else null
    }
}
