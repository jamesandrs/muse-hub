package com.bidunnn.musehub.core.database

import androidx.room.withTransaction
import com.bidunnn.musehub.core.common.quota.ParsedQuotaReading
import com.bidunnn.musehub.core.common.quota.QuotaAttributionResolver
import com.bidunnn.musehub.core.common.quota.QuotaBonusFormatter
import com.bidunnn.musehub.core.common.quota.QuotaPreviousSnapshot
import com.bidunnn.musehub.core.common.quota.QuotaPriorValues
import com.bidunnn.musehub.core.common.quota.QuotaReadingMerge
import com.bidunnn.musehub.core.common.quota.QuotaSourceStatus
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class QuotaRepository @Inject constructor(
    private val database: MuseHubDatabase,
    private val accountDao: AccountDao,
    private val quotaDao: QuotaDao,
    private val clock: Clock,
) {
    fun observeLatestByAccount(): Flow<Map<String, QuotaSnapshotEntity>> =
        quotaDao.observeLatestForAllAccounts().map { rows ->
            rows.associateBy { it.accountId }
        }

    fun observeLatestForAccount(accountId: String): Flow<QuotaSnapshotEntity?> =
        quotaDao.observeLatestForAccount(accountId)

    fun observeAttributionItems(snapshotId: String): Flow<List<QuotaAttributionItemEntity>> =
        quotaDao.observeItemsForSnapshot(snapshotId)

    suspend fun recordReading(accountId: String, reading: ParsedQuotaReading): Boolean {
        val nowMs = clock.millis()
        return database.withTransaction {
            val previous = quotaDao.getLatestForAccount(accountId)
            if (previous != null && reading.capturedAtMs <= previous.capturedAtMs) {
                return@withTransaction false
            }
            val prior = previous?.let {
                QuotaPriorValues(
                    weeklyFreePercent = it.weeklyFreePercent,
                    bonusRemainingValue = it.bonusRemainingValue,
                    bonusUnitLabel = it.bonusUnitLabel,
                    bonusRawText = it.bonusRawText,
                    bonusPercentRemaining = it.bonusPercentRemaining,
                    bonusLeftText = it.bonusLeftText,
                    bonusNeverExpires = it.bonusNeverExpires,
                    bonusStale = it.bonusStale,
                    resetAtUtcMs = it.resetAtUtcMs,
                )
            }
            val merged = QuotaReadingMerge.merge(prior, reading, nowMs)
            val prevSnapshot = previous?.let {
                QuotaPreviousSnapshot(
                    weeklyFreePercent = it.weeklyFreePercent,
                    resetAtUtcMs = it.resetAtUtcMs,
                    capturedAtMs = it.capturedAtMs,
                )
            }
            val resolved = QuotaAttributionResolver.resolve(merged, prevSnapshot)
            val resetMs = merged.resetAtUtcMs
            val sourceStatus = when {
                resetMs != null && nowMs >= resetMs -> QuotaSourceStatus.AWAITING_RESET_SYNC
                merged.weeklyFreePercent == null &&
                    merged.bonusRemainingValue == null &&
                    merged.bonusRawText.isNullOrBlank() &&
                    merged.bonusPercentRemaining == null &&
                    merged.bonusLeftText.isNullOrBlank() ->
                    QuotaSourceStatus.UNAVAILABLE
                else -> QuotaSourceStatus.FRESH
            }
            val snapshotId = UUID.randomUUID().toString()
            val snapshot = QuotaSnapshotEntity(
                id = snapshotId,
                accountId = accountId,
                weeklyFreePercent = merged.weeklyFreePercent?.coerceIn(0, 100),
                bonusRemainingValue = merged.bonusRemainingValue,
                bonusUnitLabel = merged.bonusUnitLabel,
                bonusRawText = merged.bonusRawText,
                bonusPercentRemaining = merged.bonusPercentRemaining,
                bonusLeftText = merged.bonusLeftText,
                bonusNeverExpires = merged.bonusNeverExpires,
                bonusStale = merged.bonusStale,
                resetAtUtcMs = merged.resetAtUtcMs,
                sourceStatus = sourceStatus,
                attributionTier = resolved.tier,
                estimatedDeltaPercent = resolved.estimatedDeltaPercent,
                capturedAtMs = reading.capturedAtMs,
            )
            val items = resolved.items.mapIndexed { index, item ->
                QuotaAttributionItemEntity(
                    id = UUID.randomUUID().toString(),
                    snapshotId = snapshotId,
                    bucketKind = item.bucketKind,
                    label = item.label,
                    remainingValue = item.remainingValue,
                    limitValue = item.limitValue,
                    unitLabel = item.unitLabel,
                    percentRemaining = item.percentRemaining?.coerceIn(0, 100),
                    isEstimated = item.isEstimated,
                    sortOrder = index,
                )
            }
            quotaDao.insertSnapshotWithItems(snapshot, items)
            quotaDao.pruneOlderThan(accountId, keepCount = MAX_SNAPSHOTS_PER_ACCOUNT)

            val bonusDisplay = QuotaBonusFormatter.display(
                raw = merged.bonusRawText,
                percentRemaining = merged.bonusPercentRemaining,
                leftText = merged.bonusLeftText,
                remainingValue = merged.bonusRemainingValue,
                unitLabel = merged.bonusUnitLabel,
                neverExpires = merged.bonusNeverExpires,
                stale = false,
            )
            accountDao.updateQuota(
                id = accountId,
                pct = snapshot.weeklyFreePercent,
                bonus = bonusDisplay,
                resetMs = snapshot.resetAtUtcMs,
                fetchedMs = snapshot.capturedAtMs,
            )
            true
        }
    }

    private companion object {
        const val MAX_SNAPSHOTS_PER_ACCOUNT = 30
    }
}
