package com.bidunnn.musehub.core.common.quota

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaRscAndMergeTest {
    private val origin = "https://muse.ai/usage"
    private val capturedAt = 1_700_000_000_000L

    @Test
    fun rscPayloadConvertsUsedPercentToRemainingPolarity() {
        val json = """{"ok":true,"source":"rsc_action","planUsedPercent":35,"unlimited":false,"depleted":false,"resetAtEpochRaw":1799159400,"topupTotal":100,"topupBalance":40,"extraValue":"$5 top-up","planLabel":"Pro"}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        reading!!
        assertEquals(65, reading.weeklyFreePercent)
        assertEquals(40.0, reading.bonusRemainingValue!!, 0.001)
        assertEquals("$5 top-up", reading.bonusRawText)
        assertEquals(1_799_159_400_000L, reading.resetAtUtcMs)
        assertEquals(2, reading.attributionItems.size)
        assertEquals(QuotaBucketKind.FREE_WEEKLY, reading.attributionItems[0].bucketKind)
        assertEquals(65, reading.attributionItems[0].percentRemaining)
        assertEquals(QuotaBucketKind.ADDITIONAL, reading.attributionItems[1].bucketKind)
        assertEquals(40.0, reading.attributionItems[1].remainingValue!!, 0.001)
    }

    @Test
    fun rscUnlimitedAndDepletedFlagsMapTo100And0() {
        val unlimited = QuotaUsageParser.extract(
            QuotaRawPayload("""{"source":"rsc_action","unlimited":true,"depleted":false}""", origin, capturedAt),
        )
        assertEquals(100, unlimited!!.weeklyFreePercent)
        assertTrue(unlimited.unlimited)

        val depleted = QuotaUsageParser.extract(
            QuotaRawPayload("""{"source":"rsc_action","unlimited":false,"depleted":true}""", origin, capturedAt),
        )
        assertEquals(0, depleted!!.weeklyFreePercent)
        assertTrue(depleted.depleted)
    }

    @Test
    fun numericEpochSecondsResetIsNormalizedToMillis() {
        val json = """{"weeklyFreePercent": 55, "resetAtUtcMs": 1799159400}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertEquals(1_799_159_400_000L, reading!!.resetAtUtcMs)
    }

    @Test
    fun diagnosticReportsMatchedAndUnmatchedFields() {
        val res = QuotaUsageParser.extractWithDiagnostic(
            QuotaRawPayload("""{"weeklyFreePercent": 55}""", origin, capturedAt),
        )
        assertEquals(listOf("weeklyFreePercent"), res.matchedFields)
        assertTrue("resetAtUtcMs" in res.unmatchedFields)
        assertNull(res.reason)

        val rejected = QuotaUsageParser.extractWithDiagnostic(
            QuotaRawPayload("""{"weeklyFreePercent": 55}""", "https://example.com", capturedAt),
        )
        assertNull(rejected.reading)
        assertEquals("origin_rejected", rejected.reason)
    }

    @Test
    fun missingResetNeverProducesTier2Delta() {
        val curr = ParsedQuotaReading(weeklyFreePercent = 65, resetAtUtcMs = null, capturedAtMs = capturedAt)
        val resolved = QuotaAttributionResolver.resolve(
            curr,
            QuotaPreviousSnapshot(weeklyFreePercent = 72, resetAtUtcMs = null, capturedAtMs = capturedAt - 60_000L),
        )
        assertEquals(QuotaAttributionTier.TIER_3_UNAVAILABLE, resolved.tier)
        assertNull(resolved.estimatedDeltaPercent)

        val oneMissing = QuotaAttributionResolver.resolve(
            curr.copy(resetAtUtcMs = capturedAt + 86_400_000L),
            QuotaPreviousSnapshot(weeklyFreePercent = 72, resetAtUtcMs = null, capturedAtMs = capturedAt - 60_000L),
        )
        assertEquals(QuotaAttributionTier.TIER_3_UNAVAILABLE, oneMissing.tier)
    }

    @Test
    fun mergePreservesPriorValuesOnPartialReadInsideSameCycle() {
        val prior = QuotaPriorValues(
            weeklyFreePercent = 72,
            bonusRemainingValue = 40.0,
            bonusUnitLabel = "tokens",
            bonusRawText = "40 tokens",
            resetAtUtcMs = capturedAt + 86_400_000L,
        )
        val partial = ParsedQuotaReading(weeklyFreePercent = null, bonusRawText = "bonus note", capturedAtMs = capturedAt)
        val merged = QuotaReadingMerge.merge(prior, partial, nowMs = capturedAt)
        assertEquals(72, merged.weeklyFreePercent)
        assertEquals(40.0, merged.bonusRemainingValue!!, 0.001)
        assertEquals("tokens", merged.bonusUnitLabel)
        assertEquals("bonus note", merged.bonusRawText)
        assertEquals(prior.resetAtUtcMs, merged.resetAtUtcMs)
    }

    @Test
    fun mergeDoesNotCarryAcrossResetBoundaryOrExplicitDepleted() {
        val prior = QuotaPriorValues(
            weeklyFreePercent = 72,
            bonusRemainingValue = 40.0,
            resetAtUtcMs = capturedAt - 1_000L,
        )
        val partial = ParsedQuotaReading(weeklyFreePercent = null, capturedAtMs = capturedAt)
        val merged = QuotaReadingMerge.merge(prior, partial, nowMs = capturedAt)
        assertNull(merged.weeklyFreePercent)
        assertNull(merged.bonusRemainingValue)
        assertNull(merged.resetAtUtcMs)

        val sameCycle = QuotaPriorValues(
            weeklyFreePercent = 72,
            bonusRemainingValue = 40.0,
            resetAtUtcMs = capturedAt + 86_400_000L,
        )
        val depleted = ParsedQuotaReading(weeklyFreePercent = 0, capturedAtMs = capturedAt, depleted = true)
        val mergedDepleted = QuotaReadingMerge.merge(sameCycle, depleted, nowMs = capturedAt)
        assertEquals(0, mergedDepleted.weeklyFreePercent)
        assertNull(mergedDepleted.bonusRemainingValue)
    }
}
