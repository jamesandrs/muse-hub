package com.bidunnn.musehub.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseHubMigration5To6Test {
    private val v5SnapshotsDdl =
        "CREATE TABLE IF NOT EXISTS quota_snapshots (`id` TEXT NOT NULL, `accountId` TEXT NOT NULL, " +
            "`weeklyFreePercent` INTEGER, `bonusRemainingValue` REAL, `bonusUnitLabel` TEXT, `bonusRawText` TEXT, " +
            "`resetAtUtcMs` INTEGER, `sourceStatus` TEXT NOT NULL, `attributionTier` TEXT NOT NULL, " +
            "`estimatedDeltaPercent` INTEGER, `capturedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"

    private fun fakeDb(statements: MutableList<String>): SupportSQLiteDatabase =
        Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL") {
                statements += args!![0] as String
                null
            } else {
                when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    else -> null
                }
            }
        } as SupportSQLiteDatabase

    @Test
    fun migrate5To6AddsStructuredBonusColumnsAndPreservesExistingSnapshot() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                st.execute(v5SnapshotsDdl)
                st.execute(
                    "INSERT INTO quota_snapshots (id, accountId, weeklyFreePercent, bonusRawText, sourceStatus, " +
                        "attributionTier, capturedAtMs) VALUES ('s1', 'acc-1', 50, '40 tokens', 'FRESH', " +
                        "'TIER_1_EXPLICIT', 1000)",
                )
                val statements = mutableListOf<String>()
                MuseHubMigrations.MIGRATION_5_6.migrate(fakeDb(statements))
                statements.forEach { st.execute(it) }

                val columns = mutableSetOf<String>()
                st.executeQuery("PRAGMA table_info(quota_snapshots)").use { rs ->
                    while (rs.next()) columns += rs.getString("name")
                }
                listOf("bonusPercentRemaining", "bonusLeftText", "bonusNeverExpires", "bonusStale")
                    .forEach { assertTrue("$it column must exist", it in columns) }

                st.executeQuery(
                    "SELECT weeklyFreePercent, bonusRawText, bonusNeverExpires, bonusStale FROM quota_snapshots WHERE id='s1'",
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals(50, rs.getInt("weeklyFreePercent"))
                    assertEquals("40 tokens", rs.getString("bonusRawText"))
                    assertFalse(rs.getBoolean("bonusNeverExpires"))
                    assertFalse(rs.getBoolean("bonusStale"))
                }
            }
        }
    }
}
