package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SupportedRegionRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitVerificationGateTest {
    private val registry = SupportedRegionRegistry.loadBundled()

    @Test fun validatesTargetRegionAgainstRegistry() {
        assertEquals("SG", (ExitVerificationGate.validateTarget(" sg ", registry) as AppResult.Success).value)
        assertTrue(ExitVerificationGate.validateTarget("ID", registry) is AppResult.Failure)
        assertTrue(ExitVerificationGate.validateTarget("", registry) is AppResult.Failure)
        assertTrue(ExitVerificationGate.validateTarget("SGP", registry) is AppResult.Failure)
        assertTrue(ExitVerificationGate.validateTarget("12", registry) is AppResult.Failure)
    }

    @Test fun parsesTraceCrlfAndRejectsMalformedLoc() {
        val raw = "fl=123\r\nip=203.0.113.9\r\ncolo=SIN\r\nhttp=http/3\r\nloc=sg\r\nwarp=on\r\n"
        val trace = (TraceVerifier.parse(raw) as AppResult.Success).value
        assertEquals("SG", trace.countryCode)
        assertEquals("SIN", trace.colo)
        assertEquals("http/3", trace.httpVersion)
        assertTrue(trace.warpOn)

        assertTrue(TraceVerifier.parse("ip=1.2.3.4\ncolo=SIN\nwarp=on") is AppResult.Failure)
        assertTrue(TraceVerifier.parse("loc=\n") is AppResult.Failure)
        assertTrue(TraceVerifier.parse("loc=SGX\n") is AppResult.Failure)
        assertTrue(TraceVerifier.parse("loc=1A\n") is AppResult.Failure)
        assertTrue(TraceVerifier.parse("") is AppResult.Failure)
        assertTrue(TraceVerifier.TRACE_URLS.any { it.contains("1.1.1.1") })
        assertTrue(TraceVerifier.TRACE_URLS.any { it.contains("cdn-cgi/trace") })
    }

    @Test fun vpnOffAndUnverifiedStatesBlockEgress() {
        assertTrue(TunnelState.Idle.blocksWebViewEgress)
        assertTrue(TunnelState.Connecting.blocksWebViewEgress)
        assertTrue(TunnelState.Verifying.blocksWebViewEgress)
        assertTrue(TunnelState.FailedBlocked("SG", "US", "mismatch").blocksWebViewEgress)

        val sgTrace = ExitTrace("203.0.113.1", "SG", "SIN", "http/3", warpOn = false)
        val verified = ExitVerificationGate.verify(sgTrace, "SG", allowAnySupported = false, registry = registry, rttMs = 12)
        assertTrue(verified is TunnelState.VerifiedConnected)
        assertFalse(verified.blocksWebViewEgress)
    }

    @Test fun mismatchAndUnsupportedTargetAreBlocked() {
        val jpTrace = ExitTrace("203.0.113.2", "JP", "NRT", "http/3", warpOn = true)
        val mismatch = FailClosedGuard.evaluate(jpTrace, "SG", allowAnySupported = false, registry = registry)
        assertTrue(mismatch is TunnelState.FailedBlocked)
        assertTrue(mismatch.blocksWebViewEgress)

        val unsupportedTarget = FailClosedGuard.evaluate(jpTrace, "ID", allowAnySupported = true, registry = registry)
        assertTrue(unsupportedTarget is TunnelState.FailedBlocked)
        assertTrue(unsupportedTarget.blocksWebViewEgress)

        val unsupportedExit = FailClosedGuard.evaluate(
            ExitTrace("203.0.113.3", "ID", "CGK", "http/2", warpOn = false),
            "SG",
            allowAnySupported = true,
            registry = registry,
        )
        assertTrue(unsupportedExit is TunnelState.FailedBlocked)
        assertTrue(unsupportedExit.blocksWebViewEgress)
    }

    @Test fun retriesMaxThreeTimesWithBackoffThenBlocks() = runTest {
        val delays = mutableListOf<Long>()
        var probes = 0
        val states = mutableListOf<TunnelState>()
        val result = ExitVerificationGate.verifyWithRetry(
            targetCountry = "SG",
            allowAnySupported = false,
            registry = registry,
            delayMs = { delays += it },
            probe = {
                probes++
                AppResult.Failure(AppError.Network("trace timeout"))
            },
            onState = { states += it },
        )
        assertTrue(result is TunnelState.FailedBlocked)
        assertTrue(result.blocksWebViewEgress)
        assertEquals(4, probes)
        assertEquals(listOf(1_200L, 3_000L, 6_500L), delays)
        assertTrue(states.any { it is TunnelState.Connecting || it is TunnelState.Verifying })
        assertEquals(result, states.last())
    }

    @Test fun succeedsAfterRetry() = runTest {
        val delays = mutableListOf<Long>()
        var probes = 0
        val result = ExitVerificationGate.verifyWithRetry(
            targetCountry = "JP",
            allowAnySupported = false,
            registry = registry,
            delayMs = { delays += it },
            probe = {
                probes++
                if (probes < 3) {
                    AppResult.Failure(AppError.Network("not ready"))
                } else {
                    AppResult.Success(ExitTrace("203.0.113.2", "JP", "NRT", "http/3", true) to 34)
                }
            },
        )
        assertTrue(result is TunnelState.VerifiedConnected)
        assertEquals(3, probes)
        assertEquals(listOf(1_200L, 3_000L), delays)
    }

    @Test fun stallDetectorTimesOutProbeAndRetries() = runTest {
        val delays = mutableListOf<Long>()
        var probes = 0
        val result = ExitVerificationGate.verifyWithRetry(
            targetCountry = "SG",
            allowAnySupported = false,
            registry = registry,
            stallTimeoutMs = 1_000L,
            delayMs = { delays += it },
            probe = {
                probes++
                delay(100_000L)
                AppResult.Success(ExitTrace("203.0.113.1", "SG", "SIN", "http/3", true) to 1)
            },
        )
        assertTrue(result is TunnelState.FailedBlocked)
        assertEquals(4, probes)
        assertEquals(listOf(1_200L, 3_000L, 6_500L), delays)
        assertTrue((result as TunnelState.FailedBlocked).reason.contains("timed out", ignoreCase = true))
    }

    @Test fun unsupportedTargetRegionIsBlockedWithoutProbing() = runTest {
        var probes = 0
        val result = ExitVerificationGate.verifyWithRetry(
            targetCountry = "ID",
            allowAnySupported = false,
            registry = registry,
            probe = {
                probes++
                AppResult.Success(ExitTrace("203.0.113.3", "SG", "SIN", "http/3", true) to 5)
            },
        )
        assertTrue(result is TunnelState.FailedBlocked)
        assertEquals(0, probes)
        assertTrue(result.blocksWebViewEgress)
    }

    @Test fun allowAnySupportedAcceptsSupportedExit() = runTest {
        val result = ExitVerificationGate.verifyWithRetry(
            targetCountry = "SG",
            allowAnySupported = true,
            registry = registry,
            probe = { AppResult.Success(ExitTrace("203.0.113.2", "JP", "NRT", "http/3", true) to 34) },
        )
        assertTrue(result is TunnelState.VerifiedConnected)
    }
}
