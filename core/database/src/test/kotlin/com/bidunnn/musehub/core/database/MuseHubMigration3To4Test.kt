package com.bidunnn.musehub.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Runs MIGRATION_3_4 against real SQLite (sqlite-jdbc) and checks the v3 accounts
 * row survives with vpnConflictPolicy defaulting to ASK_ON_CONFLICT. JVM-only.
 */
class MuseHubMigration3To4Test {
    private val v3AccountsDdl =
        ("CREATE TABLE IF NOT EXISTS accounts (`id` TEXT NOT NULL, `displayName` TEXT NOT NULL, `folderId` TEXT, " +
            "`sortOrder` INTEGER NOT NULL, `avatarUri` TEXT, `avatarStyle` TEXT NOT NULL, `profileKey` TEXT NOT NULL, " +
            "`isolationMode` TEXT NOT NULL, `assignedSlotIndex` INTEGER, `isPinnedKeepAlive` INTEGER NOT NULL, " +
            "`isSleeping` INTEGER NOT NULL, `isWatched` INTEGER NOT NULL, `autoApproveLevel` TEXT NOT NULL, " +
            "`lastChatUrl` TEXT NOT NULL, `lastSnippet` TEXT NOT NULL, `lastActiveAtEpochMs` INTEGER NOT NULL, " +
            "`lastAuthState` TEXT NOT NULL, `quotaWeeklyPercent` INTEGER, `quotaBonusText` TEXT, `quotaResetAtUtcMs` INTEGER, " +
            "`quotaFetchedAtMs` INTEGER, `regionPresetId` TEXT NOT NULL, `spoofConfigJson` TEXT NOT NULL, `tunnelConfigId` TEXT, " +
            "`createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")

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

    private fun openV3WithRow(): Connection {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        conn.createStatement().use { st ->
            st.execute(v3AccountsDdl)
            st.execute(
                ("INSERT INTO accounts (id, displayName, sortOrder, avatarStyle, profileKey, isolationMode, isPinnedKeepAlive, " +
                    "isSleeping, isWatched, autoApproveLevel, lastChatUrl, lastSnippet, lastActiveAtEpochMs, lastAuthState, " +
                    "regionPresetId, spoofConfigJson, createdAtMs) VALUES ('acc-1', 'Alpha', 0, 'sunset', 'mh_a', 'SHARED_POOL', " +
                    "0, 0, 0, 'L0_OFF', 'https://muse.ai', '', 1000, 'UNKNOWN', 'sg-sin', '{}', 5000)")
            )
        }
        return conn
    }

    private fun migrate(conn: Connection) {
        val statements = mutableListOf<String>()
        MuseHubMigrations.MIGRATION_3_4.migrate(fakeDb(statements))
        conn.createStatement().use { st -> statements.forEach { st.execute(it) } }
    }

    @Test
    fun migrate3To4DefaultsVpnConflictPolicyAndKeepsExistingColumns() {
        openV3WithRow().use { conn ->
            migrate(conn)
            conn.createStatement().use { st ->
                val columns = mutableSetOf<String>()
                st.executeQuery("PRAGMA table_info(accounts)").use { rs ->
                    while (rs.next()) columns += rs.getString("name")
                }
                assertTrue("vpnConflictPolicy column must exist", "vpnConflictPolicy" in columns)
                assertTrue("createdAtMs must survive", "createdAtMs" in columns)
                assertTrue("regionPresetId must survive", "regionPresetId" in columns)

                st.executeQuery("SELECT id, displayName, regionPresetId, createdAtMs, vpnConflictPolicy FROM accounts").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("acc-1", rs.getString("id"))
                    assertEquals("Alpha", rs.getString("displayName"))
                    assertEquals("sg-sin", rs.getString("regionPresetId"))
                    assertEquals(5000L, rs.getLong("createdAtMs"))
                    assertEquals("ASK_ON_CONFLICT", rs.getString("vpnConflictPolicy"))
                    assertTrue(!rs.next())
                }
            }
        }
    }
}
