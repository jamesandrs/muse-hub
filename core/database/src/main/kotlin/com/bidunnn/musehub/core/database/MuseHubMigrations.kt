package com.bidunnn.musehub.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object MuseHubMigrations {
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `quota_snapshots` (
                    `id` TEXT NOT NULL,
                    `accountId` TEXT NOT NULL,
                    `weeklyFreePercent` INTEGER,
                    `bonusRemainingValue` REAL,
                    `bonusUnitLabel` TEXT,
                    `bonusRawText` TEXT,
                    `resetAtUtcMs` INTEGER,
                    `sourceStatus` TEXT NOT NULL,
                    `attributionTier` TEXT NOT NULL,
                    `estimatedDeltaPercent` INTEGER,
                    `capturedAtMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_quota_snapshots_accountId_capturedAtMs` ON `quota_snapshots` (`accountId`, `capturedAtMs`)",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `quota_attribution_items` (
                    `id` TEXT NOT NULL,
                    `snapshotId` TEXT NOT NULL,
                    `bucketKind` TEXT NOT NULL,
                    `label` TEXT NOT NULL,
                    `remainingValue` REAL,
                    `limitValue` REAL,
                    `unitLabel` TEXT,
                    `percentRemaining` INTEGER,
                    `isEstimated` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`snapshotId`) REFERENCES `quota_snapshots`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_quota_attribution_items_snapshotId` ON `quota_attribution_items` (`snapshotId`)",
            )
        }
    }
}
