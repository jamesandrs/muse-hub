package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpoofScriptBuilderTest {
    private val jp = SupportedRegionRegistry.loadBundled().findById("jp-tyo")!!

    @Test fun buildsCoherentScriptWithCanvasNoiseOffByDefault() {
        val cfg = SpoofConfig.forRegion(jp)
        assertFalse(cfg.canvasNoiseEnabled)
        assertTrue(cfg.webRtcRelayOnly)
        assertFalse(cfg.userAgent.contains("; wv"))

        val js = SpoofScriptBuilder.build(cfg, jp, sessionSeed = 42L)
        assertTrue(js.contains("Asia/Tokyo"))
        assertTrue(js.contains("ja-JP"))
        assertTrue(js.contains("userAgentData"))
        assertTrue(js.contains("getHighEntropyValues"))
        assertTrue(js.contains("getTimezoneOffset"))
        assertTrue(js.contains("geolocation"))
        assertTrue(js.contains("RTCPeerConnection"))
        assertFalse("Canvas noise must stay OFF by default", js.contains("__mhCanvasNoise"))

        val noisyJs = SpoofScriptBuilder.build(cfg.copy(canvasNoiseEnabled = true), jp, sessionSeed = 42L)
        assertTrue(noisyJs.contains("__mhCanvasNoise"))
    }

    @Test fun jitterIsDeterministicPerSeedAndCloseToCityCenter() {
        val c1 = SpoofScriptBuilder.jitteredCoords(jp, seed = 99L)
        val c2 = SpoofScriptBuilder.jitteredCoords(jp, seed = 99L)
        assertEquals(c1, c2)
        assertTrue(abs(c1.first - jp.latitude) <= 0.025)
        assertTrue(abs(c1.second - jp.longitude) <= 0.025)
    }

    @Test fun escapesQuotesAndBuildsTimezonePrompt() {
        val tricky = SpoofConfig.forRegion(jp).copy(userAgent = "Mozilla/5.0 \"Quoted\" Chrome/138")
        val js = SpoofScriptBuilder.build(tricky, jp, sessionSeed = 1L)
        assertTrue(js.contains("Quoted"))
        assertFalse(js.contains(" \"Quoted\" "))
        assertEquals("change my timezone to Asia/Tokyo", SpoofScriptBuilder.timezoneSyncPrompt(jp.ianaTimezone))
    }

    @Test fun webrtcWrapperPreservesPrototypeReportsDiagAndGatesRelayOnVerified() {
        val cfg = SpoofConfig.forRegion(jp)
        assertTrue(cfg.webRtcRelayOnly)
        val js = SpoofScriptBuilder.build(cfg, jp, sessionSeed = 42L)
        assertTrue(js.contains("__mhTunnelVerified"))
        assertTrue(js.contains("generateCertificate"))
        assertTrue(js.contains("typ host"))
        assertTrue(js.contains("__mhDiag"))
        assertTrue(js.contains("window.__mhTunnelVerified!==true"))
        assertTrue(js.contains("_PC.prototype"))
        assertTrue(js.contains("iceTransportPolicy"))
    }

    @Test fun relayOnlyOffBuildsWithoutRelayGate() {
        val cfg = SpoofConfig.forRegion(jp).copy(webRtcRelayOnly = false)
        val js = SpoofScriptBuilder.build(cfg, jp, sessionSeed = 42L)
        assertFalse("relay gate must be absent when relay-only is off", js.contains("iceTransportPolicy"))
        assertFalse("host filtering must be absent when relay-only is off", js.contains("typ host"))
        assertTrue(js.contains("__mhTunnelVerified"))
    }

    @Test fun highEntropyValuesReturnFullCoherentObject() {
        val cfg = SpoofConfig.forRegion(jp)
        val js = SpoofScriptBuilder.build(cfg, jp, sessionSeed = 42L)
        assertTrue(js.contains("architecture"))
        assertTrue(js.contains("bitness"))
        assertTrue(js.contains("model"))
        assertTrue(js.contains("platformVersion"))
        assertTrue(js.contains("uaFullVersion"))
        assertTrue(js.contains("wow64"))
        assertTrue(js.contains("arm64"))
        assertTrue(js.contains("Pixel 9 Pro"))
        assertTrue(js.contains("138.0.0.0"))
    }

    @Test fun desktopPresetDerivesCoherentUserAgentDataWithoutPixelModel() {
        val cfg = SpoofConfig.forRegion(jp, DevicePresetKind.DESKTOP_CHROME)
        val js = SpoofScriptBuilder.build(cfg, jp, sessionSeed = 7L)
        assertTrue(js.contains("mobile:false"))
        assertTrue(js.contains("platform:\"Linux\""))
        assertFalse(js.contains("Pixel 9 Pro"))
        assertTrue(js.contains("\"x86\""))
        assertTrue(js.contains("\"138\""))
    }
}
