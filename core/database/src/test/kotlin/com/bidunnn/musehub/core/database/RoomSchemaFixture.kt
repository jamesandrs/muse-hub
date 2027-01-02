package com.bidunnn.musehub.core.database

import java.io.File

/**
 * Loads the exported Room schema JSON so JVM-only tests can apply the same DDL
 * Room would create on device.
 */
internal object RoomSchemaFixture {

    private const val SCHEMA_DIR = "schemas/com.bidunnn.musehub.core.database.MuseHubDatabase"

    fun load(version: Int): String {
        val candidates = listOf(
            File("$SCHEMA_DIR/$version.json"),
            File("core/database/$SCHEMA_DIR/$version.json"),
        )
        return candidates.firstOrNull { it.isFile }?.readText()
            ?: error("Missing Room schema $version.json in ${candidates.map { it.absolutePath }}")
    }

    fun createSql(schema: String, table: String): String {
        val match = Regex(""""tableName"\s*:\s*"$table",\s*"createSql"\s*:\s*"((?:[^"\\]|\\.)*)"""")
            .find(schema) ?: error("$table createSql missing from schema")
        return match.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\")
    }

    fun indexSqls(schema: String, table: String): List<String> =
        Regex(""""createSql"\s*:\s*"(CREATE (?:UNIQUE )?INDEX[^"]*)"""")
            .findAll(schema)
            .map { it.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\") }
            .filter { it.contains("INDEX IF NOT EXISTS `index_${table}_") }
            .map { it.replace("\${TABLE_NAME}", table) }
            .toList()
}
