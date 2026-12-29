package com.bidunnn.musehub.feature.vault

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.common.SecretRedactor
import com.bidunnn.musehub.core.database.SkillFormat
import com.bidunnn.musehub.core.database.SkillKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ImportedSkill(
    val title: String,
    val slashCommand: String,
    val body: String,
    val kind: SkillKind = SkillKind.SKILL,
    val format: SkillFormat = SkillFormat.MD,
)

@Serializable
data class TeamSkillPack(val version: Int = 1, val items: List<ImportedSkill> = emptyList())

object SkillImportParser {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val slugClean = Regex("""[^a-z0-9]+""")
    private val frontmatterName = Regex("""(?im)^name\s*:\s*(.+)$""")

    fun normalizeSlug(raw: String): String {
        val cleaned = raw.trim().lowercase().removePrefix("/").replace(slugClean, "-").trim(45.toChar())
        return "/${cleaned.ifBlank { "skill" }.take(24)}"
    }

    fun parseFile(filename: String, content: String): AppResult<List<ImportedSkill>> {
        if (content.isBlank()) return AppResult.Failure(AppError.Validation("File is empty"))
        val ext = filename.substringAfterLast(".", "").lowercase()
        return when (ext) {
            "json" -> parseJsonPack(content)
            "txt" -> AppResult.Success(listOf(parsePlainText(filename, content, SkillFormat.TXT)))
            else -> AppResult.Success(listOf(parsePlainText(filename, content, SkillFormat.MD)))
        }
    }

    fun exportTeamJson(items: List<ImportedSkill>): String {
        val scrubbed = items.map { it.copy(body = SecretRedactor.redact(it.body), slashCommand = normalizeSlug(it.slashCommand)) }
        return json.encodeToString(TeamSkillPack(version = 1, items = scrubbed))
    }

    private fun parsePlainText(filename: String, content: String, format: SkillFormat): ImportedSkill {
        var body = content.trim()
        var fmTitle: String? = null
        if (body.startsWith("---")) {
            val endIdx = body.indexOf("\n---", startIndex = 3)
            if (endIdx > 0) {
                val header = body.substring(3, endIdx)
                fmTitle = frontmatterName.find(header)?.groupValues?.get(1)?.trim()?.trim(34.toChar(), 39.toChar())
                body = body.substring(endIdx + 4).trim()
            }
        }
        val firstHeading = body.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("#") }?.trimStart(35.toChar())?.trim()
        val fallbackTitle = filename.substringBeforeLast(".").ifBlank { "Imported skill" }
        val title = fmTitle?.takeIf { it.isNotBlank() } ?: firstHeading?.takeIf { it.isNotBlank() } ?: fallbackTitle
        return ImportedSkill(title.take(64), normalizeSlug(title), SecretRedactor.redact(body), SkillKind.SKILL, format)
    }

    private fun parseJsonPack(content: String): AppResult<List<ImportedSkill>> = try {
        val pack = json.decodeFromString<TeamSkillPack>(content)
        val sanitized = pack.items.filter { it.title.isNotBlank() && it.body.isNotBlank() }.map {
            it.copy(title = it.title.trim().take(64), slashCommand = normalizeSlug(it.slashCommand.ifBlank { it.title }), body = SecretRedactor.redact(it.body.trim()))
        }
        if (sanitized.isEmpty()) AppResult.Failure(AppError.Validation("No valid skills found in JSON"))
        else AppResult.Success(sanitized)
    } catch (_: Exception) {
        AppResult.Failure(AppError.Validation("Invalid skill pack JSON format"))
    }
}
