package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import com.bidunnn.musehub.core.security.InMemorySecretVault
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarpIdentityAndScannerTest {

    @Test fun validatesAndMasksWarpPlusLicenseKeys() {
        val ok = WarpPlusKeyValidator.normalize("  a1B2c3D4-e5F6g7H8-i9J0k1L2  ")
        assertEquals("a1B2c3D4-e5F6g7H8-i9J0k1L2", (ok as AppResult.Success).value)
        val masked = WarpPlusKeyValidator.mask("a1B2c3D4-e5F6g7H8-i9J0k1L2")
        assertFalse(masked.contains("a1B2c3D4"))
        assertFalse(masked.contains("e5F6g7H8"))
        assertTrue(masked.endsWith("k1L2"))

        assertTrue(WarpPlusKeyValidator.normalize("") is AppResult.Failure)
        assertTrue(WarpPlusKeyValidator.normalize("short-key") is AppResult.Failure)
        assertTrue(WarpPlusKeyValidator.normalize("12345678-12345678-1234567!") is AppResult.Failure)
    }

    @Test fun isolatesAndResetsPerAccountWarpIdentitiesIndependently() = runTest {
        val vault = InMemorySecretVault()
        val mgr = WarpIdentityManager(vault)
        mgr.saveIdentity("account_a", WarpIdentityRecord(deviceTag = "A1", privateKey = "privA", endpoint = "engage.cloudflareclient.com:2408"))
        mgr.saveIdentity("account_b", WarpIdentityRecord(deviceTag = "B2", privateKey = "privB", endpoint = "engage.cloudflareclient.com:2408"))
        assertNotNull(mgr.loadIdentity("account_a"))
        assertNotNull(mgr.loadIdentity("account_b"))

        mgr.resetIdentity("account_a")
        assertNull(mgr.loadIdentity("account_a"))
        assertEquals("B2", mgr.loadIdentity("account_b")?.deviceTag)
    }

    @Test fun ranksWarpEndpointsByRttAndSupportedCountry() {
        val registry = SupportedRegionRegistry.loadBundled()
        val probes = listOf(
            WarpEndpointProbe("162.159.192.1", 2408, rttMs = 45, countryCode = "JP"),
            WarpEndpointProbe("162.159.192.2", 2408, rttMs = 8, countryCode = "ID"),
            WarpEndpointProbe("162.159.192.3", 500, rttMs = 14, countryCode = "SG"),
        )
        val ranked = WarpEndpointScanner.rank(probes, registry, strictSupportedOnly = true)
        assertEquals(listOf("SG", "JP"), ranked.map { it.countryCode })
    }

    @Test fun usqueEngineRefusesToFakeConnectedWithoutNativeAar() = runTest {
        val engine = UsqueWarpEngine(WarpIdentityManager(InMemorySecretVault()))
        assertFalse(engine.isNativeEngineAvailable())
        val res = engine.start(ResolvedTunnelConfig("c1", "a1", com.bidunnn.musehub.core.database.TunnelKind.WARP_MASQUE, "SG", false, true))
        assertTrue(res is AppResult.Failure)
        assertTrue((res as AppResult.Failure).error is AppError.Unsupported)
        assertTrue(engine.state.value.blocksWebViewEgress)
    }
}
