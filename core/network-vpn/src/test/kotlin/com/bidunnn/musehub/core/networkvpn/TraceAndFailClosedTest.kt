package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TraceAndFailClosedTest {
    private val registry = SupportedRegionRegistry.loadBundled()

    @Test fun parsesCloudflareTraceText() {
        val raw = "fl=123f\nip=203.0.113.9\ncolo=SIN\nhttp=http/3\nloc=SG\nwarp=on\n"
        val trace = (TraceVerifier.parse(raw) as AppResult.Success).value
        assertEquals("SG", trace.countryCode)
        assertEquals("SIN", trace.colo)
        assertEquals("203.0.113.9", trace.ip)
        assertEquals("http/3", trace.httpVersion)
        assertTrue(trace.warpOn)
    }

    @Test fun enforcesStrict5AFailClosedPolicy() {
        val sgTrace = ExitTrace(ip = "203.0.113.1", countryCode = "SG", colo = "SIN", httpVersion = "http/3", warpOn = true)
        val jpTrace = ExitTrace(ip = "203.0.113.2", countryCode = "JP", colo = "NRT", httpVersion = "http/3", warpOn = true)
        val idTrace = ExitTrace(ip = "203.0.113.3", countryCode = "ID", colo = "CGK", httpVersion = "http/2", warpOn = false)

        val ok = FailClosedGuard.evaluate(sgTrace, targetRegionCode = "sg", allowAnySupported = false, registry = registry)
        assertTrue(ok is TunnelState.VerifiedConnected)
        assertFalse(ok.blocksWebViewEgress)

        val mismatch = FailClosedGuard.evaluate(jpTrace, targetRegionCode = "SG", allowAnySupported = false, registry = registry)
        assertTrue(mismatch is TunnelState.FailedBlocked)
        assertTrue(mismatch.blocksWebViewEgress)

        val anySupported = FailClosedGuard.evaluate(jpTrace, targetRegionCode = "SG", allowAnySupported = true, registry = registry)
        assertTrue(anySupported is TunnelState.VerifiedConnected)

        val unsupportedEvenIfAny = FailClosedGuard.evaluate(idTrace, targetRegionCode = "SG", allowAnySupported = true, registry = registry)
        assertTrue(unsupportedEvenIfAny is TunnelState.FailedBlocked)
        assertTrue(unsupportedEvenIfAny.blocksWebViewEgress)
    }

    @Test fun boundsRetryBackoffToThreeAttempts() {
        assertEquals(1_200L, FailClosedGuard.retryDelayMs(attempt = 1))
        assertEquals(3_000L, FailClosedGuard.retryDelayMs(attempt = 2))
        assertEquals(6_500L, FailClosedGuard.retryDelayMs(attempt = 3))
        assertNull(FailClosedGuard.retryDelayMs(attempt = 4))
        assertTrue(TunnelState.Idle.blocksWebViewEgress)
        assertTrue(TunnelState.Connecting.blocksWebViewEgress)
        assertTrue(TunnelState.Verifying.blocksWebViewEgress)
    }
}
