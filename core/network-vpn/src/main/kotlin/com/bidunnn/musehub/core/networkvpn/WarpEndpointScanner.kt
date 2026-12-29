package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.SupportedRegionRegistry

object WarpEndpointScanner {
    val DEFAULT_ENDPOINTS = listOf(
        "engage.cloudflareclient.com" to 2408,
        "162.159.192.1" to 2408,
        "162.159.193.10" to 500,
        "162.159.195.1" to 4500,
    )

    fun rank(
        probes: List<WarpEndpointProbe>,
        registry: SupportedRegionRegistry,
        strictSupportedOnly: Boolean,
    ): List<WarpEndpointProbe> = probes
        .filter { it.host.isNotBlank() && it.port in 1..65535 && it.rttMs >= 0 }
        .filter { !strictSupportedOnly || registry.isSupportedCountry(it.countryCode) }
        .sortedBy { it.rttMs }
}
