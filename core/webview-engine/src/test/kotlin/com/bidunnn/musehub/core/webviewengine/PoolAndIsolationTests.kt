package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.database.IsolationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PoolAndIsolationTests {
    @Test fun protectsActiveAndPinnedSlotsFromEviction() {
        val now = 10_000_000L
        val slots = listOf(
            WarmSlotState("pin", now - 999_999L, isPinnedKeepAlive = true),
            WarmSlotState("call", now - 999_999L, isVoiceCallActive = true),
            WarmSlotState("dl", now - 999_999L, isDownloading = true),
            WarmSlotState("idle_old", now - 200_000L),
            WarmSlotState("fresh", now - 10_000L),
        )
        assertEquals(listOf("idle_old", "fresh"), WebViewPoolPolicy.pickEvictions(slots, maxWarm = 3, nowEpochMs = now))
    }
    @Test fun recommendsBudgetFromTotalRam() {
        assertEquals(PoolBudget.LOW, WebViewPoolPolicy.recommendedBudget(4_000_000_000L))
        assertEquals(PoolBudget.BALANCED, WebViewPoolPolicy.recommendedBudget(8_000_000_000L))
        assertEquals(PoolBudget.MAX, WebViewPoolPolicy.recommendedBudget(12_000_000_000L))
    }
    @Test fun blocksDedicatedSlotInMainProcessUntilM3() {
        assertTrue(IsolationModeGuard.canOpenInSharedPool(IsolationMode.SHARED_POOL))
        assertFalse(IsolationModeGuard.canOpenInSharedPool(IsolationMode.DEDICATED_SLOT))
    }
    @Test fun classifiesMuseInternalGoogleSsoAndExternalUrls() {
        assertEquals(LinkTarget.INTERNAL, PopupPolicy.classify("https://muse.ai/chat/123"))
        assertEquals(LinkTarget.INTERNAL, PopupPolicy.classify("https://app.muse.ai/settings"))
        assertEquals(LinkTarget.GOOGLE_SSO, PopupPolicy.classify("https://accounts.google.com/o/oauth2/v2/auth"))
        assertEquals(LinkTarget.EXTERNAL, PopupPolicy.classify("https://example.com/docs"))
        assertTrue(GoogleSsoDetector.isDisallowedUserAgentError("Error 403: disallowed_useragent"))
        assertFalse(GoogleSsoDetector.isDisallowedUserAgentError("Network timeout"))
    }
}
