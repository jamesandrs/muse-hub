package com.bidunnn.musehub.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Runs MIGRATION_1_2 statements against real SQLite (sqlite-jdbc) and checks the
 * resulting quota tables against the exported Room v2 schema. JVM-only: the
 * Android/Robolectric runtime is unavailable on bionic hosts.
 */
class MuseHubMigration1To2Test {

    @Test
    fun migrate1To2PreservesAccountsAndCreatesQuotaTablesWithCascade() {
        openV1().use { conn ->
            migrate(conn)
            conn.createStatement().use { st ->
                st.executeQuery(
                    "SELECT displayName, quotaWeeklyPercent, quotaBonusText, quotaResetAtUtcMs, quotaFetchedAtMs " +
                        "FROM accounts WHERE id = 'acc-1'",
                ).use { rs ->
                    assertEquals(true, rs.next())
                    assertEquals("Research", rs.getString(1))
                    assertEquals(17, rs.getInt(2))
                    assertEquals("250 tokens", rs.getString(3))
                    assertEquals(2_000_000L, rs.getLong(4))
                    assertEquals(1_000_000L, rs.getLong(5))
                }

                st.execute(
                    "INSERT INTO quota_snapshots (id, accountId, weeklyFreePercent, bonusRemainingValue, bonusUnitLabel, " +
                        "bonusRawText, resetAtUtcMs, sourceStatus, attributionTier, estimatedDeltaPercent, capturedAtMs) " +
                        "VALUES ('snap-1', 'acc-1', 17, 250.0, 'tokens', '250 tokens', 2000000, 'FRESH', 'TIER_1_EXPLICIT', NULL, 1000000)",
                )
                st.execute(
                    "INSERT INTO quota_attribution_items (id, snapshotId, bucketKind, label, remainingValue, limitValue, " +
                        "unitLabel, percentRemaining, isEstimated, sortOrder) " +
                        "VALUES ('item-1', 'snap-1', 'BONUS', 'Bonus pool', 250.0, 500.0, 'tokens', 50, 0, 0)",
                )
                st.execute("DELETE FROM quota_snapshots WHERE id = 'snap-1'")
                st.executeQuery("SELECT COUNT(*) FROM quota_attribution_items WHERE snapshotId = 'snap-1'").use { c ->
                    c.next()
                    assertEquals(0, c.getInt(1))
                }
            }
        }
    }

    @Test
    fun migratedQuotaTablesMatchRoomV2Schema() {
        val schema = RoomSchemaFixture.load(2)
        openV1().use { migrated ->
            migrate(migrated)
            DriverManager.getConnection("jdbc:sqlite::memory:").use { reference ->
                reference.createStatement().use { st ->
                    listOf("quota_snapshots", "quota_attribution_items").forEach { table ->
                        st.execute(RoomSchemaFixture.createSql(schema, table).replace("\${TABLE_NAME}", table))
                        RoomSchemaFixture.indexSqls(schema, table).forEach { st.execute(it) }
                    }
                }
                listOf("quota_snapshots", "quota_attribution_items").forEach { table ->
                    assertEquals(tableShape(migrated, table), tableShape(reference, table))
                    assertEquals(indexShape(migrated, table), indexShape(reference, table))
                }
            }
        }
    }

    private fun openV1(): Connection {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        conn.createStatement().use { st ->
            st.execute("PRAGMA foreign_keys = ON")
            st.execute(RoomSchemaFixture.createSql(RoomSchemaFixture.load(1), "accounts").replace("\${TABLE_NAME}", "accounts"))
            st.execute(
                "INSERT INTO accounts (id, displayName, sortOrder, avatarStyle, profileKey, isolationMode, " +
                    "isPinnedKeepAlive, isSleeping, isWatched, autoApproveLevel, lastChatUrl, lastSnippet, " +
                    "lastActiveAtEpochMs, lastAuthState, quotaWeeklyPercent, quotaBonusText, quotaResetAtUtcMs, " +
                    "quotaFetchedAtMs, regionPresetId, spoofConfigJson, createdAtMs) " +
                    "VALUES ('acc-1', 'Research', 0, 'sunset', 'mh_research', 'SHARED_POOL', 0, 0, 0, 'L0_OFF', " +
                    "'https://muse.ai', 'hello', 1000, 'LOGGED_IN', 17, '250 tokens', 2000000, 1000000, " +
                    "'sg-sin', '{}', 500)",
            )
        }
        return conn
    }

    private fun migrate(conn: Connection) {
        val statements = mutableListOf<String>()
        MuseHubMigrations.MIGRATION_1_2.migrate(fakeDb(statements))
        conn.createStatement().use { st -> statements.forEach { st.execute(it) } }
    }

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

    private fun tableShape(conn: Connection, table: String): List<String> {
        val shape = mutableListOf<String>()
        conn.createStatement().use { st ->
            st.executeQuery("PRAGMA table_info($table)").use { rs ->
                while (rs.next()) {
                    shape += listOf(
                        rs.getString("name"),
                        rs.getString("type").uppercase(),
                        rs.getInt("notnull").toString(),
                        rs.getString("dflt_value") ?: "<none>",
                        rs.getInt("pk").toString(),
                    ).joinToString("|")
                }
            }
        }
        return shape.sorted()
    }

    private fun indexShape(conn: Connection, table: String): List<String> {
        val indices = mutableListOf<String>()
        conn.createStatement().use { st ->
            st.executeQuery(
                "SELECT name, sql FROM sqlite_master WHERE type = 'index' AND tbl_name = '$table'",
            ).use { rs ->
                while (rs.next()) {
                    val name = rs.getString("name")
                    if (name.startsWith("sqlite_autoindex")) continue
                    indices += name + "|" + (rs.getString("sql") ?: "").replace(table, "T")
                }
            }
        }
        return indices.sorted()
    }
}
