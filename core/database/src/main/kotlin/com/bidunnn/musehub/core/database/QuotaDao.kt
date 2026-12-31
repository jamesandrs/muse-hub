package com.bidunnn.musehub.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface QuotaDao {
    @Query(
        """
        SELECT s.* FROM quota_snapshots s
        INNER JOIN (
            SELECT accountId, MAX(capturedAtMs) AS maxCapturedAt
            FROM quota_snapshots
            GROUP BY accountId
        ) latest
        ON s.accountId = latest.accountId AND s.capturedAtMs = latest.maxCapturedAt
        """,
    )
    fun observeLatestForAllAccounts(): Flow<List<QuotaSnapshotEntity>>

    @Query("SELECT * FROM quota_snapshots WHERE accountId = :accountId ORDER BY capturedAtMs DESC LIMIT 1")
    fun observeLatestForAccount(accountId: String): Flow<QuotaSnapshotEntity?>

    @Query("SELECT * FROM quota_snapshots WHERE accountId = :accountId ORDER BY capturedAtMs DESC LIMIT 1")
    suspend fun getLatestForAccount(accountId: String): QuotaSnapshotEntity?

    @Query("SELECT * FROM quota_attribution_items WHERE snapshotId = :snapshotId ORDER BY sortOrder ASC")
    fun observeItemsForSnapshot(snapshotId: String): Flow<List<QuotaAttributionItemEntity>>

    @Query("SELECT * FROM quota_attribution_items WHERE snapshotId IN (:snapshotIds) ORDER BY sortOrder ASC")
    fun observeItemsForSnapshots(snapshotIds: List<String>): Flow<List<QuotaAttributionItemEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSnapshot(snapshot: QuotaSnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAttributionItems(items: List<QuotaAttributionItemEntity>)

    @Transaction
    suspend fun insertSnapshotWithItems(
        snapshot: QuotaSnapshotEntity,
        items: List<QuotaAttributionItemEntity>,
    ) {
        insertSnapshot(snapshot)
        if (items.isNotEmpty()) {
            insertAttributionItems(items)
        }
    }

    @Query(
        """
        DELETE FROM quota_snapshots
        WHERE accountId = :accountId
        AND id NOT IN (
            SELECT id FROM quota_snapshots
            WHERE accountId = :accountId
            ORDER BY capturedAtMs DESC
            LIMIT :keepCount
        )
        """,
    )
    suspend fun pruneOlderThan(accountId: String, keepCount: Int = 30)
}
