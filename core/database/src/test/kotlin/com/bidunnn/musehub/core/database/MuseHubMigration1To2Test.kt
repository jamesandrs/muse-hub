package com.bidunnn.musehub.core.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MuseHubMigration1To2Test {

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation(),
        databaseClass = MuseHubDatabase::class.java,
        specs = emptyList(),
        openFactory = FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate1To2PreservesAccountsAndCreatesQuotaTablesWithCascade() {
        val dbName = "musehub_migration_test.db"
        helper.createDatabase(dbName, 1).apply {
            val values = ContentValues().apply {
                put("id", "acc-1")
                put("displayName", "Research")
                put("sortOrder", 0)
                put("avatarStyle", "sunset")
                put("profileKey", "mh_research")
                put("isolationMode", "SHARED_POOL")
                put("isPinnedKeepAlive", 0)
                put("isSleeping", 0)
                put("isWatched", 0)
                put("autoApproveLevel", "L0_OFF")
                put("lastChatUrl", "https://muse.ai")
                put("lastSnippet", "hello")
                put("lastActiveAtEpochMs", 1_000L)
                put("lastAuthState", "LOGGED_IN")
                put("quotaWeeklyPercent", 17)
                put("quotaBonusText", "250 tokens")
                put("quotaResetAtUtcMs", 2_000_000L)
                put("quotaFetchedAtMs", 1_000_000L)
                put("regionPresetId", "sg-sin")
                put("spoofConfigJson", "{}")
                put("createdAtMs", 500L)
            }
            insert("accounts", SQLiteDatabase.CONFLICT_ABORT, values)
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            dbName,
            2,
            true,
            MuseHubMigrations.MIGRATION_1_2,
        )
        migrated.query("PRAGMA foreign_keys = ON").close()
        migrated.query("SELECT id, displayName, quotaWeeklyPercent, quotaBonusText, quotaResetAtUtcMs, quotaFetchedAtMs FROM accounts WHERE id = 'acc-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Research", cursor.getString(1))
            assertEquals(17, cursor.getInt(2))
            assertEquals("250 tokens", cursor.getString(3))
            assertEquals(2_000_000L, cursor.getLong(4))
            assertEquals(1_000_000L, cursor.getLong(5))
        }

        migrated.execSQL(
            """
            INSERT INTO quota_snapshots (
                id, accountId, weeklyFreePercent, bonusRemainingValue, bonusUnitLabel,
                bonusRawText, resetAtUtcMs, sourceStatus, attributionTier, estimatedDeltaPercent, capturedAtMs
            ) VALUES ('snap-1', 'acc-1', 17, 250.0, 'tokens', '250 tokens', 2000000, 'FRESH', 'TIER_1_EXPLICIT', NULL, 1000000)
            """.trimIndent(),
        )
        migrated.execSQL(
            """
            INSERT INTO quota_attribution_items (
                id, snapshotId, bucketKind, label, remainingValue, limitValue,
                unitLabel, percentRemaining, isEstimated, sortOrder
            ) VALUES ('item-1', 'snap-1', 'BONUS', 'Bonus pool', 250.0, 500.0, 'tokens', 50, 0, 0)
            """.trimIndent(),
        )
        migrated.execSQL("DELETE FROM quota_snapshots WHERE id = 'snap-1'")
        migrated.query("SELECT COUNT(*) FROM quota_attribution_items WHERE snapshotId = 'snap-1'").use { c ->
            c.moveToFirst()
            assertEquals(0, c.getInt(0))
        }
        migrated.close()

        val roomDb = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext(),
            MuseHubDatabase::class.java,
            dbName,
        ).addMigrations(MuseHubMigrations.MIGRATION_1_2, MuseHubMigrations.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        assertNotNull(roomDb.quotaDao())
        assertNull(roomDb.openHelper.readableDatabase.query("SELECT id FROM quota_snapshots").use {
            if (it.moveToFirst()) it.getString(0) else null
        })
        roomDb.close()
    }
}
