package com.bidunnn.musehub.feature.network

import com.bidunnn.musehub.core.common.SupportedRegion
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.networkvpn.ExitTrace
import com.bidunnn.musehub.core.networkvpn.TunnelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkStateMapperTest {
    private val trace = ExitTrace(ip = "203.0.113.1", countryCode = "SG", colo = "SIN", httpVersion = "http/3", warpOn = true)

    @Test fun heroStatusCoversAllTunnelStates() {
        assertEquals("Verified · SG (SIN)", NetworkStateMapper.heroStatus(TunnelState.VerifiedConnected(trace, 12)))
        assertEquals("Blocked / Error", NetworkStateMapper.heroStatus(TunnelState.FailedBlocked("SG", "US", "mismatch")))
        assertEquals("Connecting...", NetworkStateMapper.heroStatus(TunnelState.Connecting))
        assertEquals("Connecting...", NetworkStateMapper.heroStatus(TunnelState.Verifying))
        assertEquals("Disconnected", NetworkStateMapper.heroStatus(TunnelState.Idle))
        assertEquals("Disconnected", NetworkStateMapper.heroStatus(null))
    }

    @Test fun routeStatusAndExitRttMapStates() {
        assertEquals("Verified", NetworkStateMapper.routeStatus(TunnelState.VerifiedConnected(trace, 12)))
        assertEquals("Blocked", NetworkStateMapper.routeStatus(TunnelState.FailedBlocked("SG", "US", "mismatch")))
        assertEquals("Reconnecting", NetworkStateMapper.routeStatus(TunnelState.Connecting))
        assertEquals("Reconnecting", NetworkStateMapper.routeStatus(TunnelState.Verifying))
        assertEquals("Disconnected", NetworkStateMapper.routeStatus(TunnelState.Idle))

        assertEquals("SG · 12 ms", NetworkStateMapper.exitRtt(TunnelState.VerifiedConnected(trace, 12)))
        assertEquals("— · — ms", NetworkStateMapper.exitRtt(TunnelState.Idle))
    }

    @Test fun normalizesTransportAndWarpIdLabels() {
        assertEquals("HTTP/3", NetworkStateMapper.transportLabel("http/3"))
        assertEquals("HTTP/2", NetworkStateMapper.transportLabel("http/2"))
        assertEquals("HTTP/3", NetworkStateMapper.transportLabel("h3"))
        assertEquals("—", NetworkStateMapper.transportLabel(""))
        assertEquals("#A4", NetworkStateMapper.warpIdLabel("device-a4"))
        assertEquals("#—", NetworkStateMapper.warpIdLabel(null))
        assertEquals("#—", NetworkStateMapper.warpIdLabel("  "))
    }

    @Test fun buildsFeaturedExitPillsWithUkLabelAndOverflow() {
        val countries = listOf("SG", "US", "JP", "GB", "DE") + (0 until 45).map { i ->
            String(charArrayOf('A' + i / 26, 'A' + i % 26))
        }
        val registry = SupportedRegionRegistry(
            version = 1,
            updatedAt = "2026-12-31",
            regions = countries.mapIndexed { index, code ->
                SupportedRegion(
                    id = "r$index",
                    countryCode = code,
                    countryName = code,
                    cityName = code,
                    ianaTimezone = "UTC",
                    acceptLanguage = "en",
                    languages = listOf("en"),
                    latitude = 0.0,
                    longitude = 0.0,
                )
            },
        )
        val pills = NetworkStateMapper.exitPills(registry, selectedCountry = "gb")
        assertEquals(listOf("SG", "US", "JP", "UK", "DE"), pills.take(5).map { it.label })
        assertEquals("+45", pills.last().label)
        assertTrue(pills.first { it.label == "UK" }.isSelected)
        assertTrue(pills.first { it.label == "UK" }.countryCode == "GB")
    }
}
