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

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `audit_events_new` (
                    `id` TEXT NOT NULL,
                    `accountId` TEXT NOT NULL,
                    `accountDisplayName` TEXT NOT NULL DEFAULT '',
                    `slotLabel` TEXT NOT NULL DEFAULT 'shared',
                    `approvalId` TEXT NOT NULL,
                    `toolAction` TEXT NOT NULL DEFAULT '',
                    `category` TEXT NOT NULL,
                    `targetHost` TEXT NOT NULL,
                    `repository` TEXT,
                    `branchRef` TEXT,
                    `targetPath` TEXT,
                    `summary` TEXT NOT NULL,
                    `source` TEXT NOT NULL,
                    `decision` TEXT NOT NULL,
                    `policyLevel` TEXT NOT NULL DEFAULT '',
                    `createdTrustRule` INTEGER NOT NULL DEFAULT 0,
                    `trustRuleId` TEXT,
                    `trustRuleScope` TEXT,
                    `buttonMatched` TEXT,
                    `matchStrategy` TEXT NOT NULL DEFAULT 'data-testid',
                    `triggerSource` TEXT NOT NULL DEFAULT 'fresh_mutation',
                    `appState` TEXT NOT NULL DEFAULT 'foreground',
                    `visibilityState` TEXT NOT NULL DEFAULT 'visible',
                    `queuePosition` INTEGER,
                    `queueTotal` INTEGER,
                    `dedupeCooldownInfo` TEXT,
                    `outcomeStatus` TEXT NOT NULL DEFAULT 'resolved',
                    `reason` TEXT,
                    `errorDetail` TEXT,
                    `durationMs` INTEGER,
                    `timestampMs` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `audit_events_new` (id, accountId, approvalId, category, targetHost, summary, source, decision, timestampMs)
                SELECT id, accountId, approvalId, category, host, summary, source, decision, timestampMs FROM `audit_events`
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE `audit_events`")
            db.execSQL("ALTER TABLE `audit_events_new` RENAME TO `audit_events`")
            db.execSQL("CREATE UNIQUE INDEX `index_audit_events_approvalId` ON `audit_events` (`approvalId`)")
            db.execSQL("CREATE INDEX `index_audit_events_timestampMs` ON `audit_events` (`timestampMs`)")
        }
    }

    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `accounts` ADD COLUMN `vpnConflictPolicy` TEXT NOT NULL DEFAULT 'ASK_ON_CONFLICT'",
            )
        }
    }

    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `avatarLocalPath` TEXT")
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `avatarSourceUrl` TEXT")
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `avatarSource` TEXT NOT NULL DEFAULT 'NONE'")
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `avatarFetchedAtMs` INTEGER")
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `avatarFetchFailedAtMs` INTEGER")
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `avatarFailureCount` INTEGER NOT NULL DEFAULT 0")
        }
    }

    val MIGRATION_5_6: Migration = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `quota_snapshots` ADD COLUMN `bonusPercentRemaining` INTEGER")
            db.execSQL("ALTER TABLE `quota_snapshots` ADD COLUMN `bonusLeftText` TEXT")
            db.execSQL("ALTER TABLE `quota_snapshots` ADD COLUMN `bonusNeverExpires` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `quota_snapshots` ADD COLUMN `bonusStale` INTEGER NOT NULL DEFAULT 0")
        }
    }
}
