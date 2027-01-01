package com.bidunnn.musehub.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Runs MIGRATION_2_3 statements against real SQLite (sqlite-jdbc) and checks
 * the resulting table against the exported Room v3 schema. JVM-only: the
 * Android/Robolectric runtime is unavailable on bionic hosts.
 */
class MuseHubMigration2To3Test {

    private val v2AuditDdl = listOf(
        "CREATE TABLE audit_events (id TEXT NOT NULL, accountId TEXT NOT NULL, approvalId TEXT NOT NULL, " +
            "category TEXT NOT NULL, host TEXT NOT NULL, summary TEXT NOT NULL, source TEXT NOT NULL, " +
            "decision TEXT NOT NULL, timestampMs INTEGER NOT NULL, canUndo INTEGER NOT NULL, PRIMARY KEY(id))",
        "CREATE UNIQUE INDEX index_audit_events_approvalId ON audit_events(approvalId)",
        "CREATE INDEX index_audit_events_timestampMs ON audit_events(timestampMs)",
    )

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

    private fun openV2WithRows(): Connection {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        conn.createStatement().use { st ->
            v2AuditDdl.forEach { st.execute(it) }
            st.execute(
                "INSERT INTO audit_events (id, accountId, approvalId, category, host, summary, source, decision, timestampMs, canUndo) " +
                    "VALUES ('bydzid-row', 'acc-1', 'apr-1', 'ACTION', 'github.com', 'Delete a GitHub file', 'MANUAL', 'ALLOW', 1000, 1)",
            )
            st.execute(
                "INSERT INTO audit_events (id, accountId, approvalId, category, host, summary, source, decision, timestampMs, canUndo) " +
                    "VALUES ('bidunnn0-row', 'acc-2', 'apr-2', 'CONNECTOR_READ', 'muse.ai', 'List commits', 'AUTO_L3', 'ALWAYS_ALLOW', 2000, 0)",
            )
        }
        return conn
    }

    private fun migrate(conn: Connection) {
        val statements = mutableListOf<String>()
        MuseHubMigrations.MIGRATION_2_3.migrate(fakeDb(statements))
        conn.createStatement().use { st -> statements.forEach { st.execute(it) } }
    }

    @Test
    fun migrate2To3PreservesExistingAuditRowsAndDefaults() {
        openV2WithRows().use { conn ->
            migrate(conn)
            conn.createStatement().use { st ->
                val rows = mutableListOf<List<Any?>>()
                st.executeQuery(
                    "SELECT id, targetHost, accountDisplayName, slotLabel, createdTrustRule, matchStrategy, " +
                        "triggerSource, appState, visibilityState, outcomeStatus, policyLevel, timestampMs, source, decision " +
                        "FROM audit_events ORDER BY timestampMs DESC",
                ).use { rs ->
                    while (rs.next()) {
                        rows += listOf(
                            rs.getString("id"),
                            rs.getString("targetHost"),
                            rs.getString("accountDisplayName"),
                            rs.getString("slotLabel"),
                            rs.getInt("createdTrustRule"),
                            rs.getString("matchStrategy"),
                            rs.getString("triggerSource"),
                            rs.getString("appState"),
                            rs.getString("visibilityState"),
                            rs.getString("outcomeStatus"),
                            rs.getString("policyLevel"),
                            rs.getLong("timestampMs"),
                            rs.getString("source"),
                            rs.getString("decision"),
                        )
                    }
                }
                assertEquals(2, rows.size)
                // Newest first (matches observeRecentAudit ORDER BY timestampMs DESC).
                assertEquals("bidunnn0-row", rows[0][0])
                assertEquals("muse.ai", rows[0][1])
                assertEquals("bydzid-row", rows[1][0])
                assertEquals("github.com", rows[1][1])

                rows.forEach { row ->
                    assertEquals("", row[2])
                    assertEquals("shared", row[3])
                    assertEquals(0, row[4])
                    assertEquals("data-testid", row[5])
                    assertEquals("fresh_mutation", row[6])
                    assertEquals("foreground", row[7])
                    assertEquals("visible", row[8])
                    assertEquals("resolved", row[9])
                    assertEquals("", row[10])
                }
                assertEquals(2000L, rows[0][11])
                assertEquals("AUTO_L3", rows[0][12])
                assertEquals("ALWAYS_ALLOW", rows[0][13])
                assertEquals(1000L, rows[1][11])
                assertEquals("MANUAL", rows[1][12])
                assertEquals("ALLOW", rows[1][13])
            }
        }
    }

    @Test
    fun migrate2To3DropsLegacyColumnsAndRecreatesIndices() {
        openV2WithRows().use { conn ->
            migrate(conn)
            conn.createStatement().use { st ->
                val columns = mutableSetOf<String>()
                st.executeQuery("PRAGMA table_info(audit_events)").use { rs ->
                    while (rs.next()) columns += rs.getString("name")
                }
                assertTrue("host column must be gone", "host" !in columns)
                assertTrue("canUndo column must be gone", "canUndo" !in columns)
                assertTrue("targetHost column must exist", "targetHost" in columns)

                val indices = mutableMapOf<String, Boolean>()
                st.executeQuery(
                    "SELECT name, sql FROM sqlite_master WHERE type = 'index' AND tbl_name = 'audit_events'",
                ).use { rs ->
                    while (rs.next()) {
                        val name = rs.getString("name")
                        if (name.startsWith("sqlite_autoindex")) continue
                        indices[name] = (rs.getString("sql") ?: "").contains("UNIQUE", ignoreCase = true)
                    }
                }
                assertEquals(true, indices["index_audit_events_approvalId"])
                assertEquals(false, indices["index_audit_events_timestampMs"])

                try {
                    st.execute(
                        "INSERT INTO audit_events (id, accountId, approvalId, category, source, decision, timestampMs) " +
                            "VALUES ('dup', 'acc-3', 'apr-1', 'ACTION', 'MANUAL', 'ALLOW', 3000)",
                    )
                    fail("approvalId unique index must reject duplicates")
                } catch (expected: SQLException) {
                    assertNotNull(expected.message)
                }
            }
        }
    }

    @Test
    fun migratedTableMatchesRoomV3Schema() {
        val schema = loadSchemaJson(3)
        assertTrue("v3 schema must declare version 3", Regex(""""version"\s*:\s*3""").containsMatchIn(schema))
        val roomAuditDdl = extractAuditCreateSql(schema)
            .replace("\${TABLE_NAME}", "audit_events")
        val roomIndexDdls = Regex(""""createSql"\s*:\s*"(CREATE (?:UNIQUE )?INDEX[^"]*audit_events[^"]*)"""")
            .findAll(schema)
            .map { it.groupValues[1].replace("\${TABLE_NAME}", "audit_events") }
            .toList()
        assertEquals(2, roomIndexDdls.size)

        openV2WithRows().use { conn ->
            migrate(conn)
            conn.createStatement().use { st ->
                st.execute(roomAuditDdl.replace("audit_events", "audit_events_room"))
                roomIndexDdls.forEach { ddl ->
                    st.execute(ddl.replace("audit_events", "audit_events_room"))
                }
                assertEquals(tableShape(conn, "audit_events"), tableShape(conn, "audit_events_room"))
                assertEquals(indexNames(conn, "audit_events"), indexNames(conn, "audit_events_room"))
            }
        }
    }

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

    private fun indexNames(conn: Connection, table: String): List<String> {
        val names = mutableListOf<String>()
        conn.createStatement().use { st ->
            st.executeQuery(
                "SELECT name, sql FROM sqlite_master WHERE type = 'index' AND tbl_name = '$table'",
            ).use { rs ->
                while (rs.next()) {
                    val name = rs.getString("name")
                    if (name.startsWith("sqlite_autoindex")) continue
                    names += name.replace(table, "T") + "|" + (rs.getString("sql") ?: "").replace(table, "T")
                }
            }
        }
        return names.sorted()
    }

    private fun loadSchemaJson(version: Int): String {
        val candidates = listOf(
            File("schemas/com.bidunnn.musehub.core.database.MuseHubDatabase/$version.json"),
            File("core/database/schemas/com.bidunnn.musehub.core.database.MuseHubDatabase/$version.json"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: error("Missing Room schema $version.json in ${candidates.map { it.absolutePath }}")
    }

    private fun extractAuditCreateSql(schema: String): String {
        val match = Regex(
            """"tableName"\s*:\s*"audit_events",\s*"createSql"\s*:\s*"((?:[^"\\]|\\.)*)"""",
        ).find(schema) ?: error("audit_events createSql missing from schema")
        return match.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\")
    }
}
