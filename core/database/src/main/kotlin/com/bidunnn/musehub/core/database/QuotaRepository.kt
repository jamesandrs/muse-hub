package com.bidunnn.musehub.core.database

import androidx.room.withTransaction
import com.bidunnn.musehub.core.common.quota.ParsedQuotaReading
import com.bidunnn.musehub.core.common.quota.QuotaAttributionResolver
import com.bidunnn.musehub.core.common.quota.QuotaPreviousSnapshot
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
            val prevSnapshot = previous?.let {
                QuotaPreviousSnapshot(
                    weeklyFreePercent = it.weeklyFreePercent,
                    resetAtUtcMs = it.resetAtUtcMs,
                    capturedAtMs = it.capturedAtMs,
                )
            }
            val resolved = QuotaAttributionResolver.resolve(reading, prevSnapshot)
            val resetMs = reading.resetAtUtcMs
            val sourceStatus = when {
                resetMs != null && nowMs >= resetMs -> QuotaSourceStatus.AWAITING_RESET_SYNC
                reading.weeklyFreePercent == null && reading.bonusRemainingValue == null && reading.bonusRawText.isNullOrBlank() ->
                    QuotaSourceStatus.UNAVAILABLE
                else -> QuotaSourceStatus.FRESH
            }
            val snapshotId = UUID.randomUUID().toString()
            val snapshot = QuotaSnapshotEntity(
                id = snapshotId,
                accountId = accountId,
                weeklyFreePercent = reading.weeklyFreePercent?.coerceIn(0, 100),
                bonusRemainingValue = reading.bonusRemainingValue,
                bonusUnitLabel = reading.bonusUnitLabel,
                bonusRawText = reading.bonusRawText,
                resetAtUtcMs = reading.resetAtUtcMs,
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

            val bonusDisplay = reading.bonusRawText?.takeIf { it.isNotBlank() }
                ?: reading.bonusRemainingValue?.let { value ->
                    val formatted = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
                    listOfNotNull(formatted, reading.bonusUnitLabel?.takeIf { it.isNotBlank() }).joinToString(" ")
                }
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
