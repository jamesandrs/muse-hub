package com.bidunnn.musehub.core.common.quota

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaBonusParserTest {
    private val origin = "https://muse.ai/usage"
    private val capturedAt = 1_700_000_000_000L

    @Test
    fun rscSubscriptionSiblingTopupFieldsPopulateBonus() {
        val json = """
            {
              "ok": true,
              "source": "rsc_action",
              "planUsedPercent": 50,
              "unlimited": false,
              "depleted": false,
              "resetAtEpochRaw": 1799301360,
              "topupTotal": 1000,
              "topupBalance": 946,
              "topupRowValueLabel": "5% used (946M tokens left)",
              "topupRowLabel": "Additional tokens",
              "topupNeverExpires": true,
              "planLabel": "Free plan"
            }
        """.trimIndent()
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        reading!!
        assertEquals(50, reading.weeklyFreePercent)
        assertEquals(946.0, reading.bonusRemainingValue!!, 0.001)
        assertEquals(95, reading.bonusPercentRemaining)
        assertEquals("946M tokens left", reading.bonusLeftText)
        assertTrue(reading.bonusNeverExpires)
        val bonusRaw = reading.bonusRawText.orEmpty()
        assertTrue(bonusRaw.contains("95% remaining"))
        assertTrue(bonusRaw.contains("946M tokens left"))
        assertTrue(bonusRaw.contains("Never expires"))
        val bonusItem = reading.attributionItems.single { it.bucketKind == QuotaBucketKind.ADDITIONAL }
        assertEquals(95, bonusItem.percentRemaining)
        assertEquals(946.0, bonusItem.remainingValue!!, 0.001)
        assertTrue(bonusItem.label.contains("Additional tokens"))
    }

    @Test
    fun rscTopupRowValueLabelAloneDerivesRemainingPercentAndTokenLeft() {
        val json = """{"source":"rsc_action","planUsedPercent":50,"topupRowValueLabel":"5% used (946M tokens left)","topupNeverExpires":true}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        reading!!
        assertEquals(50, reading.weeklyFreePercent)
        assertEquals(95, reading.bonusPercentRemaining)
        assertEquals("946M tokens left", reading.bonusLeftText)
        assertTrue(reading.bonusNeverExpires)
        assertEquals(946.0, reading.bonusRemainingValue!!, 0.001)
        assertEquals("M tokens left", reading.bonusUnitLabel)
        val bonusItem = reading.attributionItems.single { it.bucketKind == QuotaBucketKind.ADDITIONAL }
        assertEquals(95, bonusItem.percentRemaining)
        assertEquals("946M tokens left", bonusItem.unitLabel)
    }

    @Test
    fun rscPartialFreePlanOnlyDoesNotFabricateBonus() {
        val json = """{"source":"rsc_action","planUsedPercent":50,"resetAtEpochRaw":1799301360}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        reading!!
        assertEquals(50, reading.weeklyFreePercent)
        assertNull(reading.bonusRemainingValue)
        assertNull(reading.bonusPercentRemaining)
        assertNull(reading.bonusLeftText)
        assertFalse(reading.bonusNeverExpires)
        assertNull(reading.bonusRawText)
        assertTrue(reading.attributionItems.none { it.bucketKind == QuotaBucketKind.ADDITIONAL })
    }

    @Test
    fun passiveAdditionalTokensBlockDerivesRemainingPercentLeftTextAndNeverExpires() {
        val json = """
            {
              "weeklyFreePercent": 50,
              "bonusUsedPercent": 5,
              "bonusLeftText": "946M tokens left",
              "bonusNeverExpires": true,
              "bonusRawText": "Additional tokens\n5% used (946M tokens left)\nNever expires"
            }
        """.trimIndent()
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        reading!!
        assertEquals(50, reading.weeklyFreePercent)
        assertEquals(95, reading.bonusPercentRemaining)
        assertEquals("946M tokens left", reading.bonusLeftText)
        assertTrue(reading.bonusNeverExpires)
        val bonusRaw = reading.bonusRawText.orEmpty()
        assertTrue(bonusRaw.contains("95% remaining"))
        assertTrue(bonusRaw.contains("946M tokens left"))
        assertTrue(bonusRaw.contains("Never expires"))
        val bonusItem = reading.attributionItems.single { it.bucketKind == QuotaBucketKind.ADDITIONAL }
        assertEquals(95, bonusItem.percentRemaining)
        assertEquals("Additional tokens · Never expires", bonusItem.label)
    }

    @Test
    fun passiveRawAdditionalTokensTextWithoutStructuredFieldsStillParses() {
        val json = """{"bonusRawText":"Additional tokens\n5% used (946M tokens left)\nNever expires"}"""
        val reading = QuotaUsageParser.extract(QuotaRawPayload(json, origin, capturedAt))
        assertNotNull(reading)
        reading!!
        assertNull(reading.weeklyFreePercent)
        assertEquals(95, reading.bonusPercentRemaining)
        assertEquals("946M tokens left", reading.bonusLeftText)
        assertTrue(reading.bonusNeverExpires)
        assertTrue(reading.attributionItems.any { it.bucketKind == QuotaBucketKind.ADDITIONAL })
    }

    @Test
    fun passiveAbsentBonusReturnsNullsAndNoBonusItem() {
        val reading = QuotaUsageParser.extract(QuotaRawPayload("""{"weeklyFreePercent": 50}""", origin, capturedAt))
        assertNotNull(reading)
        reading!!
        assertNull(reading.bonusRemainingValue)
        assertNull(reading.bonusPercentRemaining)
        assertNull(reading.bonusLeftText)
        assertFalse(reading.bonusNeverExpires)
        assertTrue(reading.attributionItems.none { it.bucketKind == QuotaBucketKind.ADDITIONAL })
    }

    @Test
    fun candidateKeysAreSanitizedToNamesAndTypesOnly() {
        val result = QuotaUsageParser.extractWithDiagnostic(
            QuotaRawPayload(
                """{"source":"rsc_action","planUsedPercent":50,"candidateKeys":["additionalTokens:object","bonusBalance:number","secretValue:SUPERSECRET","authToken:abc123"]}""",
                origin,
                capturedAt,
            ),
        )
        assertEquals(listOf("additionalTokens:object", "bonusBalance:number"), result.unmatchedKeys)
    }

    @Test
    fun partialRefreshPreservesPriorBonusAndMarksItStaleUntilFreshBonusArrives() {
        val prior = QuotaPriorValues(
            weeklyFreePercent = 50,
            bonusRemainingValue = 946.0,
            bonusUnitLabel = "M tokens left",
            bonusRawText = "95% remaining · 946M tokens left · Never expires",
            bonusPercentRemaining = 95,
            bonusLeftText = "946M tokens left",
            bonusNeverExpires = true,
            bonusStale = false,
            resetAtUtcMs = capturedAt + 86_400_000L,
        )
        val partial = ParsedQuotaReading(weeklyFreePercent = 50, capturedAtMs = capturedAt)
        val merged = QuotaReadingMerge.merge(prior, partial, nowMs = capturedAt)
        assertEquals(95, merged.bonusPercentRemaining)
        assertEquals("946M tokens left", merged.bonusLeftText)
        assertTrue(merged.bonusNeverExpires)
        assertTrue(merged.bonusStale)
        assertEquals(946.0, merged.bonusRemainingValue!!, 0.001)

        val fresh = ParsedQuotaReading(
            weeklyFreePercent = 50,
            bonusRemainingValue = 900.0,
            bonusPercentRemaining = 90,
            bonusLeftText = "900M tokens left",
            bonusNeverExpires = true,
            bonusRawText = "90% remaining · 900M tokens left · Never expires",
            capturedAtMs = capturedAt + 60_000L,
        )
        val refreshed = QuotaReadingMerge.merge(prior, fresh, nowMs = capturedAt + 60_000L)
        assertFalse(refreshed.bonusStale)
        assertEquals(90, refreshed.bonusPercentRemaining)
        assertEquals(900.0, refreshed.bonusRemainingValue!!, 0.001)
    }

    @Test
    fun resolverAddsAdditionalItemFromCarriedBonusWhenExplicitItemsOnlyHaveWeekly() {
        val prior = QuotaPriorValues(
            weeklyFreePercent = 50,
            bonusRemainingValue = 946.0,
            bonusUnitLabel = "M tokens left",
            bonusRawText = "95% remaining · 946M tokens left · Never expires",
            bonusPercentRemaining = 95,
            bonusLeftText = "946M tokens left",
            bonusNeverExpires = true,
            resetAtUtcMs = capturedAt + 86_400_000L,
        )
        val partial = ParsedQuotaReading(
            weeklyFreePercent = 50,
            attributionItems = listOf(
                QuotaAttributionItem(QuotaBucketKind.FREE_WEEKLY, "Weekly free", percentRemaining = 50),
            ),
            capturedAtMs = capturedAt,
        )
        val merged = QuotaReadingMerge.merge(prior, partial, nowMs = capturedAt)
        val resolved = QuotaAttributionResolver.resolve(merged, null)
        assertEquals(QuotaAttributionTier.TIER_1_EXPLICIT, resolved.tier)
        assertTrue(resolved.items.any { it.bucketKind == QuotaBucketKind.FREE_WEEKLY })
        val bonusItem = resolved.items.single { it.bucketKind == QuotaBucketKind.ADDITIONAL }
        assertEquals(95, bonusItem.percentRemaining)
        assertTrue(bonusItem.label.contains("Additional tokens"))
        assertTrue(bonusItem.label.contains("stale"))
    }
}
