package com.bidunnn.musehub.core.database

import java.sql.Connection
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Runs the DAO queries against real SQLite (sqlite-jdbc) using the exported Room
 * v6 schema. JVM-only: the Android/Robolectric runtime is unavailable on bionic
 * hosts.
 */
class QuotaDaoSqlTest {

    private val latestForAccountSql =
        "SELECT * FROM quota_snapshots WHERE accountId = ? ORDER BY capturedAtMs DESC LIMIT 1"

    private val latestForAllAccountsSql = """
        SELECT s.* FROM quota_snapshots s
        INNER JOIN (
            SELECT accountId, MAX(capturedAtMs) AS maxCapturedAt
            FROM quota_snapshots
            GROUP BY accountId
        ) latest
        ON s.accountId = latest.accountId AND s.capturedAtMs = latest.maxCapturedAt
    """.trimIndent()

    private val pruneSql = """
        DELETE FROM quota_snapshots
        WHERE accountId = ?
        AND id NOT IN (
            SELECT id FROM quota_snapshots
            WHERE accountId = ?
            ORDER BY capturedAtMs DESC
            LIMIT ?
        )
    """.trimIndent()

    private val updateQuotaSql =
        "UPDATE accounts SET quotaWeeklyPercent = ?, quotaBonusText = ?, quotaResetAtUtcMs = ?, " +
            "quotaFetchedAtMs = ? WHERE id = ?"

    @Test
    fun latestForAccountUsesCapturedAtMsNotInsertOrder() {
        openV6().use { conn ->
            insertAccount(conn, "acc-1")
            insertSnapshot(conn, "snap-300", "acc-1", capturedAtMs = 300)
            insertSnapshot(conn, "snap-100", "acc-1", capturedAtMs = 100)
            insertSnapshot(conn, "snap-200", "acc-1", capturedAtMs = 200)
            insertSnapshot(conn, "other-999", "acc-2", capturedAtMs = 999)

            assertEquals("snap-300", conn.latestForAccount("acc-1"))
            assertEquals("other-999", conn.latestForAccount("acc-2"))
        }
    }

    @Test
    fun latestQueriesReturnOneNewestSnapshotPerAccount() {
        openV6().use { conn ->
            insertSnapshot(conn, "snap-a1", "acc-1", capturedAtMs = 100)
            insertSnapshot(conn, "snap-a2", "acc-1", capturedAtMs = 200)
            insertSnapshot(conn, "snap-b1", "acc-2", capturedAtMs = 50)
            insertSnapshot(conn, "snap-b2", "acc-2", capturedAtMs = 300)

            val ids = mutableSetOf<String>()
            conn.createStatement().use { st ->
                st.executeQuery(latestForAllAccountsSql).use { rs ->
                    while (rs.next()) ids += rs.getString("id")
                }
            }
            assertEquals(setOf("snap-a2", "snap-b2"), ids)
        }
    }

    @Test
    fun pruneKeepsNewestSnapshotsPerAccountAndCascadesOldItems() {
        openV6().use { conn ->
            (1..35).forEach { index ->
                val id = "snap-a-$index"
                insertSnapshot(conn, id, "acc-1", capturedAtMs = index * 1_000L)
                insertItem(conn, id)
            }
            (1..3).forEach { index ->
                val id = "snap-b-$index"
                insertSnapshot(conn, id, "acc-2", capturedAtMs = index * 1_000L)
                insertItem(conn, id)
            }

            conn.prune("acc-1", keepCount = 30)

            assertEquals(30, conn.count("quota_snapshots", "acc-1"))
            assertEquals(3, conn.count("quota_snapshots", "acc-2"))
            assertEquals(30, conn.count("quota_attribution_items", "acc-1"))
            assertEquals(3, conn.count("quota_attribution_items", "acc-2"))
            assertNull(conn.scalarString("SELECT id FROM quota_snapshots WHERE id = 'snap-a-5'"))
            assertEquals("snap-a-6", conn.scalarString("SELECT id FROM quota_snapshots WHERE id = 'snap-a-6'"))
        }
    }

    @Test
    fun updateQuotaMirrorsSummaryOntoAccountAndClearsItOnNull() {
        openV6().use { conn ->
            insertAccount(conn, "acc-1")

            conn.prepareStatement(updateQuotaSql).use { ps ->
                ps.setInt(1, 72)
                ps.setString(2, "1500 tokens")
                ps.setLong(3, 2_000_000L)
                ps.setLong(4, 1_700_000_000_000L)
                ps.setString(5, "acc-1")
                ps.executeUpdate()
            }
            conn.createStatement().use { st ->
                st.executeQuery(
                    "SELECT quotaWeeklyPercent, quotaBonusText, quotaResetAtUtcMs, quotaFetchedAtMs " +
                        "FROM accounts WHERE id = 'acc-1'",
                ).use { rs ->
                    assertEquals(true, rs.next())
                    assertEquals(72, rs.getInt(1))
                    assertEquals("1500 tokens", rs.getString(2))
                    assertEquals(2_000_000L, rs.getLong(3))
                    assertEquals(1_700_000_000_000L, rs.getLong(4))
                }
            }

            conn.prepareStatement(updateQuotaSql).use { ps ->
                ps.setNull(1, java.sql.Types.INTEGER)
                ps.setNull(2, java.sql.Types.VARCHAR)
                ps.setNull(3, java.sql.Types.INTEGER)
                ps.setLong(4, 1_700_000_000_000L)
                ps.setString(5, "acc-1")
                ps.executeUpdate()
            }
            conn.createStatement().use { st ->
                st.executeQuery("SELECT quotaWeeklyPercent, quotaBonusText, quotaResetAtUtcMs FROM accounts WHERE id = 'acc-1'")
                    .use { rs ->
                        assertEquals(true, rs.next())
                        assertNull(rs.getObject(1))
                        assertNull(rs.getObject(2))
                        assertNull(rs.getObject(3))
                    }
            }
        }
    }

    private fun openV6(): Connection {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        val schema = RoomSchemaFixture.load(6)
        conn.createStatement().use { st ->
            st.execute("PRAGMA foreign_keys = ON")
            listOf("accounts", "quota_snapshots", "quota_attribution_items").forEach { table ->
                st.execute(RoomSchemaFixture.createSql(schema, table).replace("\${TABLE_NAME}", table))
            }
            listOf("quota_snapshots", "quota_attribution_items").forEach { table ->
                RoomSchemaFixture.indexSqls(schema, table).forEach { st.execute(it) }
            }
        }
        return conn
    }

    private fun insertAccount(conn: Connection, id: String) {
        conn.prepareStatement(
            "INSERT INTO accounts (id, displayName, sortOrder, avatarSource, avatarFailureCount, avatarStyle, " +
                "profileKey, isolationMode, isPinnedKeepAlive, isSleeping, isWatched, autoApproveLevel, lastChatUrl, " +
                "lastSnippet, lastActiveAtEpochMs, lastAuthState, regionPresetId, spoofConfigJson, vpnConflictPolicy, " +
                "createdAtMs) VALUES (?, ?, 0, 'CUSTOM', 0, 'sunset', ?, 'SHARED_POOL', 0, 0, 0, 'L0_OFF', " +
                "'https://muse.ai', '', 0, 'LOGGED_OUT', 'sg-sin', '{}', 'ASK_ON_CONFLICT', 0)",
        ).use { ps ->
            ps.setString(1, id)
            ps.setString(2, id)
            ps.setString(3, "mh_$id")
            ps.executeUpdate()
        }
    }

    private fun insertSnapshot(conn: Connection, id: String, accountId: String, capturedAtMs: Long) {
        conn.prepareStatement(
            "INSERT INTO quota_snapshots (id, accountId, weeklyFreePercent, sourceStatus, attributionTier, capturedAtMs) " +
                "VALUES (?, ?, 50, 'FRESH', 'TIER_1_EXPLICIT', ?)",
        ).use { ps ->
            ps.setString(1, id)
            ps.setString(2, accountId)
            ps.setLong(3, capturedAtMs)
            ps.executeUpdate()
        }
    }

    private fun insertItem(conn: Connection, snapshotId: String) {
        conn.prepareStatement(
            "INSERT INTO quota_attribution_items (id, snapshotId, bucketKind, label, isEstimated, sortOrder) " +
                "VALUES (?, ?, 'FREE_WEEKLY', 'Weekly free', 0, 0)",
        ).use { ps ->
            ps.setString(1, "item-$snapshotId")
            ps.setString(2, snapshotId)
            ps.executeUpdate()
        }
    }

    private fun Connection.latestForAccount(accountId: String): String? =
        prepareStatement(latestForAccountSql).use { ps ->
            ps.setString(1, accountId)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getString("id") else null }
        }

    private fun Connection.prune(accountId: String, keepCount: Int) {
        prepareStatement(pruneSql).use { ps ->
            ps.setString(1, accountId)
            ps.setString(2, accountId)
            ps.setInt(3, keepCount)
            ps.executeUpdate()
        }
    }

    private fun Connection.count(table: String, accountId: String): Int {
        val sql = when (table) {
            "quota_snapshots" -> "SELECT COUNT(*) FROM quota_snapshots WHERE accountId = ?"
            else ->
                "SELECT COUNT(*) FROM quota_attribution_items WHERE snapshotId IN " +
                    "(SELECT id FROM quota_snapshots WHERE accountId = ?)"
        }
        return prepareStatement(sql).use { ps ->
            ps.setString(1, accountId)
            ps.executeQuery().use { rs ->
                rs.next()
                rs.getInt(1)
            }
        }
    }

    private fun Connection.scalarString(sql: String): String? =
        createStatement().use { st ->
            st.executeQuery(sql).use { rs -> if (rs.next()) rs.getString(1) else null }
        }
}
