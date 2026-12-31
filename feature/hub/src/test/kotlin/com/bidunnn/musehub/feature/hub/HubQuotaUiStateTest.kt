package com.bidunnn.musehub.feature.hub

import com.bidunnn.musehub.core.common.quota.QuotaAttributionTier
import com.bidunnn.musehub.core.common.quota.QuotaBucketKind
import com.bidunnn.musehub.core.common.quota.QuotaSourceStatus
import com.bidunnn.musehub.core.database.AccountEntity
import com.bidunnn.musehub.core.database.QuotaAttributionItemEntity
import com.bidunnn.musehub.core.database.QuotaSnapshotEntity
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HubQuotaUiStateTest {

    private val nowMs = Instant.parse("2027-01-05T12:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(nowMs), ZoneOffset.UTC)

    private fun account(
        id: String,
        name: String,
        pct: Int?,
        bonus: String? = null,
        resetMs: Long? = nowMs + 86_400_000L,
        fetchedMs: Long? = nowMs - 60_000L,
        sleeping: Boolean = false,
    ) = AccountEntity(
        id = id,
        displayName = name,
        profileKey = "mh_$id",
        quotaWeeklyPercent = pct,
        quotaBonusText = bonus,
        quotaResetAtUtcMs = resetMs,
        quotaFetchedAtMs = fetchedMs,
        isSleeping = sleeping,
        createdAtMs = 0L,
    )

    @Test
    fun identifiesExceededActiveAccountsAndSuggestsHealthyHandoffTarget() {
        val accounts = listOf(
            account("a", "Research", pct = 0, bonus = "200 tokens"),
            account("b", "Writing", pct = 91),
            account("c", "SleepingZero", pct = 0, sleeping = true),
        )
        val summary = HubQuotaMapper.buildSummary(accounts, emptyMap(), emptyMap(), clock)
        assertEquals(1, summary.exceeded.size)
        assertEquals("a", summary.exceeded.single().accountId)
        assertEquals("200 tokens", summary.exceeded.single().bonusText)
        assertNotNull(summary.handoff)
        assertEquals("a", summary.handoff?.sourceId)
        assertEquals("b", summary.handoff?.targetId)
    }

    @Test
    fun formatsMissingFieldsHonestlyAsEmDashAndLabelsTier3Unavailable() {
        val acc = account("u", "Fresh", pct = null, bonus = null, resetMs = null, fetchedMs = null)
        val sheet = HubQuotaMapper.buildAttributionSheet(acc, null, emptyList(), clock)
        assertEquals("—", sheet.weeklyPercentText)
        assertEquals("—", sheet.bonusText)
        assertEquals("—", sheet.resetCountdownText)
        assertEquals("—", sheet.resetUtcText)
        assertEquals("Unavailable (—)", sheet.attributionTierLabel)
        assertTrue(sheet.items.isEmpty())
    }

    @Test
    fun labelsTier2EstimatedDeltaAndAwaitingResetSyncWhenOverdue() {
        val acc = account("d", "Main", pct = 14, resetMs = nowMs - 1_000L, fetchedMs = nowMs - 120_000L)
        val snapshot = QuotaSnapshotEntity(
            id = "s1",
            accountId = "d",
            weeklyFreePercent = 14,
            resetAtUtcMs = nowMs - 1_000L,
            sourceStatus = QuotaSourceStatus.FRESH,
            attributionTier = QuotaAttributionTier.TIER_2_ESTIMATED_DELTA,
            estimatedDeltaPercent = 8,
            capturedAtMs = nowMs - 120_000L,
        )
        val items = listOf(
            QuotaAttributionItemEntity(
                id = "i1",
                snapshotId = "s1",
                bucketKind = QuotaBucketKind.ESTIMATED_DELTA,
                label = "Estimated delta",
                remainingValue = 8.0,
                unitLabel = "%",
                percentRemaining = 14,
                isEstimated = true,
            ),
        )
        val sheet = HubQuotaMapper.buildAttributionSheet(acc, snapshot, items, clock)
        assertTrue(sheet.isAwaitingResetSync)
        assertEquals("14%", sheet.weeklyPercentText)
        assertEquals("Reset due · sync pending", sheet.resetCountdownText)
        assertEquals("Estimated delta", sheet.attributionTierLabel)
        assertEquals(1, sheet.items.size)
        assertNull(HubQuotaMapper.buildSummary(listOf(acc), mapOf("d" to snapshot), emptyMap(), clock).handoff)
    }
}
