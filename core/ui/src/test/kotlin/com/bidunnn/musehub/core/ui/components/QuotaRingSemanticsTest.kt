package com.bidunnn.musehub.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class QuotaRingSemanticsTest {

    @Test
    fun mapsThresholdsToExpectedRingToneAndSweep() {
        assertEquals(QuotaRingTone.OK, QuotaRingSemantics.resolve(displayName = "Main", quotaPercent = 80, isSleeping = false).tone)
        assertEquals(QuotaRingTone.OK, QuotaRingSemantics.resolve(displayName = "Main", quotaPercent = 20, isSleeping = false).tone)
        assertEquals(QuotaRingTone.REVIEW, QuotaRingSemantics.resolve(displayName = "Main", quotaPercent = 19, isSleeping = false).tone)
        assertEquals(QuotaRingTone.REVIEW, QuotaRingSemantics.resolve(displayName = "Main", quotaPercent = 1, isSleeping = false).tone)
        assertEquals(QuotaRingTone.DANGER, QuotaRingSemantics.resolve(displayName = "Main", quotaPercent = 0, isSleeping = false).tone)
        assertEquals(QuotaRingTone.NEUTRAL, QuotaRingSemantics.resolve(displayName = "Main", quotaPercent = null, isSleeping = false).tone)
        assertEquals(QuotaRingTone.NEUTRAL, QuotaRingSemantics.resolve(displayName = "Main", quotaPercent = 90, isSleeping = true).tone)
    }

    @Test
    fun buildsExactTalkBackDescriptions() {
        assertEquals(
            "Research, 17% weekly quota remaining",
            QuotaRingSemantics.resolve("Research", 17, isSleeping = false).contentDescription,
        )
        assertEquals(
            "Main, 0% weekly quota remaining",
            QuotaRingSemantics.resolve("Main", 0, isSleeping = false).contentDescription,
        )
        assertEquals(
            "Drafts, weekly quota unavailable",
            QuotaRingSemantics.resolve("Drafts", null, isSleeping = false).contentDescription,
        )
        assertEquals(
            "Archive, 42% weekly quota remaining, reset sync pending",
            QuotaRingSemantics.resolve("Archive", 42, isSleeping = false, isAwaitingResetSync = true).contentDescription,
        )
    }

    @Test
    fun staleReadingUsesMutedNeutralRingAndHonestDescription() {
        val stale = QuotaRingSemantics.resolve("Main", 50, isSleeping = false, isStale = true)
        assertEquals(QuotaRingTone.NEUTRAL, stale.tone)
        assertEquals("Main, 50% weekly quota remaining, stale reading", stale.contentDescription)
    }

    @Test
    fun clampsOutOfRangePercentagesSafely() {
        val high = QuotaRingSemantics.resolve("Main", 140, isSleeping = false)
        assertEquals(100, high.clampedPercent)
        assertEquals("Main, 100% weekly quota remaining", high.contentDescription)

        val low = QuotaRingSemantics.resolve("Main", -5, isSleeping = false)
        assertEquals(0, low.clampedPercent)
        assertEquals(QuotaRingTone.DANGER, low.tone)
    }
}
