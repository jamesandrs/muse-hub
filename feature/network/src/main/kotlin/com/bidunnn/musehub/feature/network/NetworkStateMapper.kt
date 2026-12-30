package com.bidunnn.musehub.feature.network

import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.networkvpn.TunnelState

data class ExitPill(
    val label: String,
    val countryCode: String?,
    val isSelected: Boolean,
    val overflowCount: Int = 0,
)

object NetworkStateMapper {
    const val TRANSPORT_FALLBACK_LADDER = "WG → AWG → H3 → H2"
    private val featuredCountries = listOf("SG", "US", "JP", "GB", "DE")

    fun heroStatus(state: TunnelState?): String = when (state) {
        is TunnelState.VerifiedConnected -> {
            val colo = state.trace.colo.ifBlank { state.trace.countryCode }
            "Verified · ${state.trace.countryCode} ($colo)"
        }
        is TunnelState.FailedBlocked -> "Blocked / Error"
        TunnelState.Connecting, TunnelState.Verifying -> "Connecting..."
        TunnelState.Idle, null -> "Disconnected"
    }

    fun routeStatus(state: TunnelState?): String = when (state) {
        is TunnelState.VerifiedConnected -> "Verified"
        is TunnelState.FailedBlocked -> "Blocked"
        TunnelState.Connecting, TunnelState.Verifying -> "Reconnecting"
        TunnelState.Idle, null -> "Disconnected"
    }

    fun exitRtt(state: TunnelState?): String = when (state) {
        is TunnelState.VerifiedConnected -> "${state.trace.countryCode} · ${state.rttMs} ms"
        else -> "— · — ms"
    }

    fun transportLabel(raw: String?): String {
        val normalized = raw?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return "—"
        return when (normalized) {
            "h3", "http/3" -> "HTTP/3"
            "h2", "http/2" -> "HTTP/2"
            "h1", "http/1.1" -> "HTTP/1.1"
            else -> normalized.uppercase()
        }
    }

    fun warpIdLabel(deviceTag: String?): String {
        val clean = deviceTag?.trim()?.filter { it.isLetterOrDigit() }.orEmpty()
        if (clean.isEmpty()) return "#—"
        return "#" + clean.takeLast(2).uppercase()
    }

    fun exitPills(registry: SupportedRegionRegistry, selectedCountry: String?): List<ExitPill> {
        val selected = selectedCountry?.trim()?.uppercase()
        val allCodes = registry.allRegions().map { it.countryCode.trim().uppercase() }.distinct()
        val shown = featuredCountries.filter { it in allCodes }.map { code ->
            ExitPill(label = displayLabel(code), countryCode = code, isSelected = code == selected)
        }
        val remaining = (allCodes.size - shown.size).coerceAtLeast(0)
        if (remaining <= 0) return shown
        val overflowLabel = if (remaining >= 45) "+45" else "+$remaining"
        return shown + ExitPill(label = overflowLabel, countryCode = null, isSelected = false, overflowCount = remaining)
    }

    fun displayLabel(countryCode: String): String {
        val normalized = countryCode.trim().uppercase()
        return if (normalized == "GB") "UK" else normalized
    }
}
