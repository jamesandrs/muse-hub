package com.bidunnn.musehub.core.common.quota

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaUsageParserTest {

    private val origin = "https://muse.ai/usage"
    private val capturedAt = 1_700_000_000_000L

    @Test
    fun parsesValidFullPayloadWithTier1Attribution() {
        val json = """
            {
              "weeklyFreePercent": 68,
              "bonusRemainingValue": 1250.5,
              "bonusUnitLabel": "tokens",
              "bonusRawText": "1,250.5 tokens",
              "resetAtIso": "2027-01-05T14:30:00Z",
              "items": [
                { "bucket": "FREE_WEEKLY", "label": "Weekly free", "percentRemaining": 68 },
                { "bucket": "BONUS", "label": "Bonus pool", "remainingValue": 1250.5, "limitValue": 2000, "unitLabel": "tokens" },
                { "bucket": "ADDITIONAL", "label": "Referral pack", "remainingValue": 300, "unitLabel": "credits" }
              ]
            }
        """.trimIndent()

        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        reading!!
        assertEquals(68, reading.weeklyFreePercent)
        assertEquals(1250.5, reading.bonusRemainingValue!!, 0.001)
        assertEquals("tokens", reading.bonusUnitLabel)
        assertEquals("1,250.5 tokens", reading.bonusRawText)
        assertEquals(1799159400000L, reading.resetAtUtcMs)
        assertEquals(3, reading.attributionItems.size)
        assertEquals(QuotaBucketKind.FREE_WEEKLY, reading.attributionItems[0].bucketKind)
        assertEquals(QuotaBucketKind.BONUS, reading.attributionItems[1].bucketKind)
        assertEquals(QuotaBucketKind.ADDITIONAL, reading.attributionItems[2].bucketKind)
    }

    @Test
    fun parsesZeroPercentAndEpochMillisReset() {
        val json = """{"weeklyFreePercent": 0, "resetAtUtcMs": 1800000000000}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        assertEquals(0, reading!!.weeklyFreePercent)
        assertEquals(1_800_000_000_000L, reading.resetAtUtcMs)
        assertNull(reading.bonusRemainingValue)
        assertTrue(reading.attributionItems.isEmpty())
    }

    @Test
    fun rejectsWrongOrigin() {
        val json = """{"weeklyFreePercent": 50}"""
        assertNull(QuotaUsageParser.extract(QuotaRawPayload(json, "https://example.com/usage", capturedAt)))
    }

    @Test
    fun returnsNullForBlankMalformedOrEmptyPayloads() {
        assertNull(QuotaUsageParser.extract(QuotaRawPayload(null, origin, capturedAt)))
        assertNull(QuotaUsageParser.extract(QuotaRawPayload("", origin, capturedAt)))
        assertNull(QuotaUsageParser.extract(QuotaRawPayload("not-json", origin, capturedAt)))
        assertNull(QuotaUsageParser.extract(QuotaRawPayload("{}", origin, capturedAt)))
        assertNull(QuotaUsageParser.extract(QuotaRawPayload("[]", origin, capturedAt)))
    }

    @Test
    fun rejectsOutOfRangeAndNonNumericPercentages() {
        assertNull(QuotaUsageParser.extract(QuotaRawPayload("""{"weeklyFreePercent": -5}""", origin, capturedAt)))
        assertNull(QuotaUsageParser.extract(QuotaRawPayload("""{"weeklyFreePercent": 101}""", origin, capturedAt)))
        assertNull(QuotaUsageParser.extract(QuotaRawPayload("""{"weeklyFreePercent": "seventy"}""", origin, capturedAt)))
    }

    @Test
    fun rejectsAmbiguousLocalResetTimestampWithoutUtcOffset() {
        val json = """{"weeklyFreePercent": 45, "resetAtIso": "2027-01-05 12:00:00"}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        assertEquals(45, reading!!.weeklyFreePercent)
        assertNull(reading.resetAtUtcMs)
    }

    @Test
    fun acceptsOffsetIsoResetTimestampAndConvertsToUtcEpoch() {
        val json = """{"weeklyFreePercent": 45, "resetAtIso": "2027-01-05T19:00:00+07:00"}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        // 19:00+07:00 == 12:00Z
        assertEquals(1799150400000L, reading!!.resetAtUtcMs)
    }

    @Test
    fun ignoresUnknownItemsAndPreservesPartialBonusText() {
        val json = """{"bonusRawText": "250 bonus msgs", "items": [{"bucket": "MYSTERY", "label": "Unknown"}]}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        assertNull(reading!!.weeklyFreePercent)
        assertEquals("250 bonus msgs", reading.bonusRawText)
        assertTrue(reading.attributionItems.isEmpty())
    }

    @Test
    fun attributionResolverUsesTier2DeltaInsideSameCycleAndTier3Otherwise() {
        val resetMs = capturedAt + 86_400_000L
        val curr = ParsedQuotaReading(weeklyFreePercent = 65, resetAtUtcMs = resetMs, capturedAtMs = capturedAt)
        val sameCycle = QuotaAttributionResolver.resolve(
            curr,
            QuotaPreviousSnapshot(weeklyFreePercent = 72, resetAtUtcMs = resetMs, capturedAtMs = capturedAt - 60_000L),
        )
        assertEquals(QuotaAttributionTier.TIER_2_ESTIMATED_DELTA, sameCycle.tier)
        assertEquals(7, sameCycle.estimatedDeltaPercent)
        assertTrue(sameCycle.items.single().isEstimated)

        val acrossReset = QuotaAttributionResolver.resolve(
            curr,
            QuotaPreviousSnapshot(weeklyFreePercent = 10, resetAtUtcMs = capturedAt - 100L, capturedAtMs = capturedAt - 60_000L),
        )
        assertEquals(QuotaAttributionTier.TIER_3_UNAVAILABLE, acrossReset.tier)
        assertNull(acrossReset.estimatedDeltaPercent)

        val duplicateTime = QuotaAttributionResolver.resolve(
            curr,
            QuotaPreviousSnapshot(weeklyFreePercent = 72, resetAtUtcMs = resetMs, capturedAtMs = capturedAt),
        )
        assertEquals(QuotaAttributionTier.TIER_3_UNAVAILABLE, duplicateTime.tier)
    }
}
