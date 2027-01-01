package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaProbeGuardTest {

    @Test
    fun allowsWarmIdleMusePage() {
        val result = QuotaProbeGuard.canProbe(
            isWarm = true,
            isSleeping = false,
            isVoiceCallActive = false,
            isStreamingReply = false,
            isDownloading = false,
            currentUrl = "https://muse.ai/chat/123",
        )
        assertEquals(QuotaRefreshResult.Requested, result)
    }

    @Test
    fun blocksSleepingAndNotWarmAccounts() {
        assertTrue(
            QuotaProbeGuard.canProbe(
                isWarm = true,
                isSleeping = true,
                isVoiceCallActive = false,
                isStreamingReply = false,
                isDownloading = false,
                currentUrl = "https://muse.ai",
            ) is QuotaRefreshResult.Skipped,
        )
        assertTrue(
            QuotaProbeGuard.canProbe(
                isWarm = false,
                isSleeping = false,
                isVoiceCallActive = false,
                isStreamingReply = false,
                isDownloading = false,
                currentUrl = "https://muse.ai",
            ) is QuotaRefreshResult.Skipped,
        )
    }

    @Test
    fun blocksVoiceCallStreamingReplyAndActiveDownloads() {
        assertTrue(
            QuotaProbeGuard.canProbe(true, false, isVoiceCallActive = true, isStreamingReply = false, isDownloading = false, currentUrl = "https://muse.ai") is QuotaRefreshResult.Skipped,
        )
        assertTrue(
            QuotaProbeGuard.canProbe(true, false, isVoiceCallActive = false, isStreamingReply = true, isDownloading = false, currentUrl = "https://muse.ai") is QuotaRefreshResult.Skipped,
        )
        assertTrue(
            QuotaProbeGuard.canProbe(true, false, isVoiceCallActive = false, isStreamingReply = false, isDownloading = true, currentUrl = "https://muse.ai") is QuotaRefreshResult.Skipped,
        )
    }

    @Test
    fun blocksNonMuseOrigin() {
        assertTrue(
            QuotaProbeGuard.canProbe(true, false, false, false, false, "https://accounts.google.com/login") is QuotaRefreshResult.Skipped,
        )
        assertTrue(
            QuotaProbeGuard.canProbe(true, false, false, false, false, "about:blank") is QuotaRefreshResult.Skipped,
        )
        assertTrue(
            QuotaProbeGuard.canProbe(true, false, false, false, false, "https://muse.ai.evil.com/usage") is QuotaRefreshResult.Skipped,
        )
    }

    @Test
    fun acceptsWwwSubdomainOnMuseOrigin() {
        assertEquals(
            QuotaRefreshResult.Requested,
            QuotaProbeGuard.canProbe(true, false, false, false, false, "https://www.muse.ai/chat"),
        )
    }
}
