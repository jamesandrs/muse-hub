package com.bidunnn.musehub.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bidunnn.musehub.core.common.quota.ParsedQuotaReading
import com.bidunnn.musehub.core.common.quota.QuotaAttributionItem
import com.bidunnn.musehub.core.common.quota.QuotaAttributionTier
import com.bidunnn.musehub.core.common.quota.QuotaBucketKind
import com.bidunnn.musehub.core.common.quota.QuotaSourceStatus
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuotaDaoAndRepositoryTest {

    private lateinit var db: MuseHubDatabase
    private lateinit var repository: QuotaRepository
    private val fixedNowMs = 1_700_000_000_000L
    private val fixedClock = Clock.fixed(Instant.ofEpochMilli(fixedNowMs), ZoneOffset.UTC)

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            MuseHubDatabase::class.java,
        ).allowMainThreadQueries().build()
        repository = QuotaRepository(
            database = db,
            accountDao = db.accountDao(),
            quotaDao = db.quotaDao(),
            clock = fixedClock,
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    private suspend fun seedAccount(id: String = "acc-1", name: String = "Main") {
        db.accountDao().upsert(
            AccountEntity(
                id = id,
                displayName = name,
                profileKey = "mh_$id",
                createdAtMs = 1_000L,
            ),
        )
    }

    @Test
    fun recordReadingPersistsTier1AndMirrorsAccountSummary() = runTest {
        seedAccount()
        val resetMs = fixedNowMs + 86_400_000L
        val reading = ParsedQuotaReading(
            weeklyFreePercent = 72,
            bonusRemainingValue = 1500.0,
            bonusUnitLabel = "tokens",
            bonusRawText = "1500 tokens",
            resetAtUtcMs = resetMs,
            attributionItems = listOf(
                QuotaAttributionItem(QuotaBucketKind.FREE_WEEKLY, "Free weekly", percentRemaining = 72),
                QuotaAttributionItem(QuotaBucketKind.BONUS, "Bonus", remainingValue = 1500.0, unitLabel = "tokens"),
            ),
            capturedAtMs = fixedNowMs,
        )

        val saved = repository.recordReading("acc-1", reading)
        assertTrue(saved)

        val latest = db.quotaDao().getLatestForAccount("acc-1")!!
        assertEquals(72, latest.weeklyFreePercent)
        assertEquals(QuotaAttributionTier.TIER_1_EXPLICIT, latest.attributionTier)
        assertEquals(QuotaSourceStatus.FRESH, latest.sourceStatus)
        val items = db.quotaDao().observeItemsForSnapshot(latest.id).first()
        assertEquals(2, items.size)

        val account = db.accountDao().getById("acc-1")!!
        assertEquals(72, account.quotaWeeklyPercent)
        assertEquals("1500 tokens", account.quotaBonusText)
        assertEquals(resetMs, account.quotaResetAtUtcMs)
        assertEquals(fixedNowMs, account.quotaFetchedAtMs)
    }

    @Test
    fun recordReadingComputesTier2DeltaWithinSameResetCycle() = runTest {
        seedAccount()
        val resetMs = fixedNowMs + 86_400_000L
        repository.recordReading(
            "acc-1",
            ParsedQuotaReading(weeklyFreePercent = 80, resetAtUtcMs = resetMs, capturedAtMs = fixedNowMs - 60_000L),
        )
        repository.recordReading(
            "acc-1",
            ParsedQuotaReading(weeklyFreePercent = 74, resetAtUtcMs = resetMs, capturedAtMs = fixedNowMs),
        )

        val latest = db.quotaDao().getLatestForAccount("acc-1")!!
        assertEquals(QuotaAttributionTier.TIER_2_ESTIMATED_DELTA, latest.attributionTier)
        assertEquals(6, latest.estimatedDeltaPercent)
        val items = db.quotaDao().observeItemsForSnapshot(latest.id).first()
        assertEquals(1, items.size)
        assertTrue(items.first().isEstimated)
        assertEquals("Estimated delta", items.first().label)
    }

    @Test
    fun recordReadingDoesNotComputeTier2AcrossResetBoundary() = runTest {
        seedAccount()
        val firstResetMs = fixedNowMs - 1_000L
        val nextResetMs = fixedNowMs + 7 * 86_400_000L
        repository.recordReading(
            "acc-1",
            ParsedQuotaReading(weeklyFreePercent = 12, resetAtUtcMs = firstResetMs, capturedAtMs = fixedNowMs - 10_000L),
        )
        repository.recordReading(
            "acc-1",
            ParsedQuotaReading(weeklyFreePercent = 98, resetAtUtcMs = nextResetMs, capturedAtMs = fixedNowMs),
        )

        val latest = db.quotaDao().getLatestForAccount("acc-1")!!
        assertEquals(QuotaAttributionTier.TIER_3_UNAVAILABLE, latest.attributionTier)
        assertNull(latest.estimatedDeltaPercent)
    }

    @Test
    fun recordReadingIgnoresDuplicateAndOutOfOrderTimestamps() = runTest {
        seedAccount()
        val resetMs = fixedNowMs + 86_400_000L
        assertTrue(
            repository.recordReading(
                "acc-1",
                ParsedQuotaReading(weeklyFreePercent = 50, resetAtUtcMs = resetMs, capturedAtMs = fixedNowMs),
            ),
        )
        assertFalse(
            repository.recordReading(
                "acc-1",
                ParsedQuotaReading(weeklyFreePercent = 40, resetAtUtcMs = resetMs, capturedAtMs = fixedNowMs),
            ),
        )
        assertFalse(
            repository.recordReading(
                "acc-1",
                ParsedQuotaReading(weeklyFreePercent = 65, resetAtUtcMs = resetMs, capturedAtMs = fixedNowMs - 5_000L),
            ),
        )
        assertEquals(50, db.quotaDao().getLatestForAccount("acc-1")!!.weeklyFreePercent)
        assertEquals(50, db.accountDao().getById("acc-1")!!.quotaWeeklyPercent)
    }

    @Test
    fun recordReadingMarksOverdueResetAsAwaitingResetSyncWithoutInventing100Percent() = runTest {
        seedAccount()
        val pastResetMs = fixedNowMs - 10_000L
        repository.recordReading(
            "acc-1",
            ParsedQuotaReading(weeklyFreePercent = 14, resetAtUtcMs = pastResetMs, capturedAtMs = fixedNowMs),
        )

        val latest = db.quotaDao().getLatestForAccount("acc-1")!!
        assertEquals(14, latest.weeklyFreePercent)
        assertEquals(QuotaSourceStatus.AWAITING_RESET_SYNC, latest.sourceStatus)
    }

    @Test
    fun structuredBonusPersistsAndPartialRefreshKeepsItMarkedStale() = runTest {
        seedAccount()
        val resetMs = fixedNowMs + 86_400_000L
        repository.recordReading(
            "acc-1",
            ParsedQuotaReading(
                weeklyFreePercent = 50,
                bonusRemainingValue = 946.0,
                bonusUnitLabel = "M tokens left",
                bonusRawText = "95% remaining · 946M tokens left · Never expires",
                bonusPercentRemaining = 95,
                bonusLeftText = "946M tokens left",
                bonusNeverExpires = true,
                attributionItems = listOf(
                    QuotaAttributionItem(QuotaBucketKind.FREE_WEEKLY, "Weekly free", percentRemaining = 50),
                    QuotaAttributionItem(
                        QuotaBucketKind.ADDITIONAL,
                        "Additional tokens · Never expires",
                        remainingValue = 946.0,
                        unitLabel = "946M tokens left",
                        percentRemaining = 95,
                    ),
                ),
                resetAtUtcMs = resetMs,
                capturedAtMs = fixedNowMs - 60_000L,
            ),
        )
        val first = db.quotaDao().getLatestForAccount("acc-1")!!
        assertEquals(95, first.bonusPercentRemaining)
        assertEquals("946M tokens left", first.bonusLeftText)
        assertTrue(first.bonusNeverExpires)
        assertFalse(first.bonusStale)
        val firstItems = db.quotaDao().observeItemsForSnapshot(first.id).first()
        assertTrue(firstItems.any { it.bucketKind == QuotaBucketKind.ADDITIONAL })

        assertTrue(
            repository.recordReading(
                "acc-1",
                ParsedQuotaReading(
                    weeklyFreePercent = 50,
                    attributionItems = listOf(
                        QuotaAttributionItem(QuotaBucketKind.FREE_WEEKLY, "Weekly free", percentRemaining = 50),
                    ),
                    capturedAtMs = fixedNowMs,
                ),
            ),
        )
        val second = db.quotaDao().getLatestForAccount("acc-1")!!
        assertEquals(946.0, second.bonusRemainingValue!!, 0.001)
        assertEquals(95, second.bonusPercentRemaining)
        assertEquals("946M tokens left", second.bonusLeftText)
        assertTrue(second.bonusNeverExpires)
        assertTrue(second.bonusStale)
        val secondItems = db.quotaDao().observeItemsForSnapshot(second.id).first()
        assertTrue(secondItems.any { it.bucketKind == QuotaBucketKind.ADDITIONAL })
        assertTrue(db.accountDao().getById("acc-1")!!.quotaBonusText!!.contains("946M tokens left"))
    }

    @Test
    fun partialReadingPreservesPriorValidQuotaAndReset() = runTest {
        seedAccount()
        val resetMs = fixedNowMs + 86_400_000L
        repository.recordReading(
            "acc-1",
            ParsedQuotaReading(
                weeklyFreePercent = 72,
                bonusRawText = "40 tokens",
                resetAtUtcMs = resetMs,
                capturedAtMs = fixedNowMs - 60_000L,
            ),
        )
        val saved = repository.recordReading(
            "acc-1",
            ParsedQuotaReading(weeklyFreePercent = null, capturedAtMs = fixedNowMs),
        )
        assertTrue(saved)
        val latest = db.quotaDao().getLatestForAccount("acc-1")!!
        assertEquals(72, latest.weeklyFreePercent)
        assertEquals("40 tokens", latest.bonusRawText)
        assertEquals(resetMs, latest.resetAtUtcMs)
        val account = db.accountDao().getById("acc-1")!!
        assertEquals(72, account.quotaWeeklyPercent)
        assertEquals("40 tokens", account.quotaBonusText)
        assertEquals(resetMs, account.quotaResetAtUtcMs)
    }
}
