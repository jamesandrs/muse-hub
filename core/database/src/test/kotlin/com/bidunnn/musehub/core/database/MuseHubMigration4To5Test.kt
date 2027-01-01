package com.bidunnn.musehub.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseHubMigration4To5Test {
    private val v4AccountsDdl =
        ("CREATE TABLE IF NOT EXISTS accounts (`id` TEXT NOT NULL, `displayName` TEXT NOT NULL, `folderId` TEXT, " +
            "`sortOrder` INTEGER NOT NULL, `avatarUri` TEXT, `avatarStyle` TEXT NOT NULL, `profileKey` TEXT NOT NULL, " +
            "`isolationMode` TEXT NOT NULL, `assignedSlotIndex` INTEGER, `isPinnedKeepAlive` INTEGER NOT NULL, " +
            "`isSleeping` INTEGER NOT NULL, `isWatched` INTEGER NOT NULL, `autoApproveLevel` TEXT NOT NULL, " +
            "`lastChatUrl` TEXT NOT NULL, `lastSnippet` TEXT NOT NULL, `lastActiveAtEpochMs` INTEGER NOT NULL, " +
            "`lastAuthState` TEXT NOT NULL, `quotaWeeklyPercent` INTEGER, `quotaBonusText` TEXT, `quotaResetAtUtcMs` INTEGER, " +
            "`quotaFetchedAtMs` INTEGER, `regionPresetId` TEXT NOT NULL, `spoofConfigJson` TEXT NOT NULL, `tunnelConfigId` TEXT, " +
            "`vpnConflictPolicy` TEXT NOT NULL DEFAULT 'ASK_ON_CONFLICT', `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")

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

    private fun openV4WithRow(): Connection {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        conn.createStatement().use { st ->
            st.execute(v4AccountsDdl)
            st.execute(
                ("INSERT INTO accounts (id, displayName, sortOrder, avatarUri, avatarStyle, profileKey, isolationMode, " +
                    "isPinnedKeepAlive, isSleeping, isWatched, autoApproveLevel, lastChatUrl, lastSnippet, lastActiveAtEpochMs, " +
                    "lastAuthState, regionPresetId, spoofConfigJson, vpnConflictPolicy, createdAtMs) VALUES " +
                    "('acc-1', 'Alpha', 0, 'data:image/webp;base64,AAAA', 'sunset', 'mh_a', 'SHARED_POOL', " +
                    "0, 0, 0, 'L0_OFF', 'https://muse.ai', '', 1000, 'UNKNOWN', 'sg-sin', '{}', 'ASK_ON_CONFLICT', 5000)")
            )
        }
        return conn
    }

    private fun migrate(conn: Connection) {
        val statements = mutableListOf<String>()
        MuseHubMigrations.MIGRATION_4_5.migrate(fakeDb(statements))
        conn.createStatement().use { st -> statements.forEach { st.execute(it) } }
    }

    @Test
    fun migrate4To5AddsAvatarMetadataColumnsAndPreservesLegacyUri() {
        openV4WithRow().use { conn ->
            migrate(conn)
            conn.createStatement().use { st ->
                val columns = mutableSetOf<String>()
                st.executeQuery("PRAGMA table_info(accounts)").use { rs ->
                    while (rs.next()) columns += rs.getString("name")
                }
                listOf(
                    "avatarLocalPath", "avatarSourceUrl", "avatarSource",
                    "avatarFetchedAtMs", "avatarFetchFailedAtMs", "avatarFailureCount",
                ).forEach { assertTrue("$it column must exist", it in columns) }
                assertTrue("avatarUri must survive", "avatarUri" in columns)

                st.executeQuery(
                    "SELECT id, avatarUri, avatarLocalPath, avatarSourceUrl, avatarSource, avatarFetchedAtMs, avatarFetchFailedAtMs, avatarFailureCount FROM accounts",
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals("acc-1", rs.getString("id"))
                    assertEquals("data:image/webp;base64,AAAA", rs.getString("avatarUri"))
                    assertEquals(null, rs.getString("avatarLocalPath"))
                    assertEquals(null, rs.getString("avatarSourceUrl"))
                    assertEquals("NONE", rs.getString("avatarSource"))
                    assertEquals(0L, rs.getLong("avatarFetchedAtMs"))
                    assertTrue(rs.wasNull())
                    assertEquals(0, rs.getInt("avatarFailureCount"))
                    assertFalse(rs.next())
                }
            }
        }
    }
}
