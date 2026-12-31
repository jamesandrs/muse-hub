package com.bidunnn.musehub.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        AccountEntity::class,
        FolderEntity::class,
        TunnelConfigEntity::class,
        ApprovalRuleEntity::class,
        AuditEventEntity::class,
        SkillPromptEntity::class,
        TaskBoardEntity::class,
        DownloadRecordEntity::class,
        DailyStatsEntity::class,
        QuotaSnapshotEntity::class,
        QuotaAttributionItemEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(DatabaseConverters::class)
abstract class MuseHubDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun folderDao(): FolderDao
    abstract fun tunnelDao(): TunnelDao
    abstract fun approvalDao(): ApprovalDao
    abstract fun vaultDao(): VaultDao
    abstract fun taskDao(): TaskDao
    abstract fun downloadStatsDao(): DownloadStatsDao
    abstract fun quotaDao(): QuotaDao
}
