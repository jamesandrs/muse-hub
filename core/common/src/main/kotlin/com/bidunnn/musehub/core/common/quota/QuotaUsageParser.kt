package com.bidunnn.musehub.core.common.quota

import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

object QuotaUsageParser : QuotaUsageExtractor {
    private val json = Json { ignoreUnknownKeys = true; isLenient = false }
    private val EXPECTED_FIELDS = listOf("weeklyFreePercent", "bonusRemainingValue", "resetAtUtcMs", "items")
    private val USED_PERCENT = Regex("""(?i)(\d{1,3})\s*%\s*used\b""")
    private val REMAINING_PERCENT = Regex("""(?i)(\d{1,3})\s*%\s*(?:remaining|left)\b""")
    private val PAREN_LEFT = Regex("""(?i)\(([^)]*(?:left|tokens?)[^)]*)\)""")
    private val TOKEN_LEFT = Regex("""(?i)([0-9][0-9.,]*)\s*([KMB])?\s*tokens?\s*(?:left|remaining)\b""")
    private val NEVER_EXPIRES = Regex("""(?i)never\s+expires""")

    override fun extract(payload: QuotaRawPayload): ParsedQuotaReading? =
        extractWithDiagnostic(payload).reading

    override fun extractWithDiagnostic(payload: QuotaRawPayload): QuotaParseResult {
        if (!isAllowedOrigin(payload.originUrl)) return QuotaParseResult(null, reason = "origin_rejected")
        val raw = payload.rawJson?.trim()
        if (raw.isNullOrEmpty()) return QuotaParseResult(null, reason = "empty_payload")
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject
            ?: return QuotaParseResult(null, reason = "malformed_json")
        val source = parseNonBlankString(root["source"])
        val isRsc = source == "rsc_action" ||
            root.containsKey("planUsedPercent") ||
            root.containsKey("unlimited") ||
            root.containsKey("depleted")
        return if (isRsc) parseRsc(root, payload.capturedAtMs) else parsePassive(root, payload.capturedAtMs)
    }

    private fun parseRsc(root: JsonObject, capturedAtMs: Long): QuotaParseResult {
        val unlimited = parseStrictBool(root["unlimited"]) == true
        val depleted = parseStrictBool(root["depleted"]) == true
        val usedPercent = parseStrictDouble(root["planUsedPercent"])?.takeIf { it in 0.0..100.0 }?.roundToInt()
        val weeklyPercent = when {
            unlimited -> 100
            depleted -> 0
            usedPercent != null -> (100 - usedPercent).coerceIn(0, 100)
            else -> null
        }
        val topupTotal = parseStrictDouble(root["topupTotal"])
            ?: parseStrictDouble(root["topup_total"])
        val topupBalance = parseStrictDouble(root["topupBalance"])
            ?: parseStrictDouble(root["topup_balance"])
        val topupRowValue = parseNonBlankString(root["topupRowValueLabel"])
            ?: parseNonBlankString(root["topup_row_value_label"])
            ?: parseNonBlankString(root["extraValue"])
            ?: parseNonBlankString(root["extra_value"])
        val textBonus = parseBonusText(topupRowValue)
        val explicitUsed = parseStrictPercent(root["extraUsedPercent"])
            ?: parseStrictPercent(root["bonusUsedPercent"])
            ?: parseStrictPercent(root["topupUsedPercent"])
        val bonusPercent = when {
            topupBalance != null && topupTotal != null && topupTotal > 0.0 ->
                ((topupBalance / topupTotal) * 100.0).roundToInt().coerceIn(0, 100)
            explicitUsed != null -> (100 - explicitUsed).coerceIn(0, 100)
            else -> parseStrictPercent(root["bonusPercentRemaining"])
                ?: parseStrictPercent(root["bonusRemainingPercent"])
                ?: textBonus.percentRemaining
        }
        val bonusLeft = parseNonBlankString(root["bonusLeftText"])
            ?: parseNonBlankString(root["topupLeftText"])
            ?: textBonus.leftText
        val bonusValue = topupBalance ?: textBonus.value
        val bonusUnit = parseNonBlankString(root["bonusUnitLabel"])
            ?: parseNonBlankString(root["bonus_unit_label"])
            ?: textBonus.unitLabel
        val bonusNever = parseStrictBool(root["topupNeverExpires"])
            ?: parseStrictBool(root["topup_never_expires"])
            ?: parseStrictBool(root["neverExpires"])
            ?: parseStrictBool(root["bonusNeverExpires"])
            ?: textBonus.neverExpires
        val structuredBonus = bonusPercent != null || bonusLeft != null || bonusValue != null
        val bonusRaw = when {
            textBonus.percentRemaining != null || textBonus.leftText != null ->
                QuotaBonusFormatter.compose(bonusPercent, bonusLeft, bonusValue, bonusUnit, bonusNever)
            topupRowValue != null -> topupRowValue
            topupBalance != null && topupTotal != null -> "${formatNumber(topupBalance)}/${formatNumber(topupTotal)}"
            else -> parseNonBlankString(root["bonusRawText"])
        }
        val planLabel = parseNonBlankString(root["planLabel"])
            ?: parseNonBlankString(root["usageRowLabel"])
        val resetMs = parseResetRaw(root["resetAtEpochRaw"])
            ?: parseStrictUtcEpochMs(root["resetAtUtcMs"], root["resetAtIso"])
        val items = buildList {
            if (weeklyPercent != null) {
                add(
                    QuotaAttributionItem(
                        bucketKind = QuotaBucketKind.FREE_WEEKLY,
                        label = planLabel ?: "Weekly free",
                        percentRemaining = weeklyPercent,
                    ),
                )
            }
            if (structuredBonus) {
                add(
                    QuotaAttributionItem(
                        bucketKind = QuotaBucketKind.ADDITIONAL,
                        label = bonusLabel(bonusNever),
                        remainingValue = bonusValue,
                        limitValue = topupTotal,
                        unitLabel = bonusLeft ?: bonusUnit,
                        percentRemaining = bonusPercent,
                    ),
                )
            }
        }
        val matched = buildList {
            if (weeklyPercent != null) add("weeklyFreePercent")
            if (bonusValue != null || bonusRaw != null || bonusPercent != null || bonusLeft != null) {
                add("bonusRemainingValue")
            }
            if (resetMs != null) add("resetAtUtcMs")
            if (items.isNotEmpty()) add("items")
        }
        val reading = if (weeklyPercent == null && bonusValue == null && bonusRaw == null && resetMs == null && items.isEmpty()) {
            null
        } else {
            ParsedQuotaReading(
                weeklyFreePercent = weeklyPercent,
                bonusRemainingValue = bonusValue,
                bonusUnitLabel = bonusUnit,
                bonusRawText = bonusRaw,
                bonusPercentRemaining = bonusPercent,
                bonusLeftText = bonusLeft,
                bonusNeverExpires = bonusNever,
                resetAtUtcMs = resetMs,
                attributionItems = items,
                capturedAtMs = capturedAtMs,
                unlimited = unlimited,
                depleted = depleted,
            )
        }
        return QuotaParseResult(
            reading = reading,
            matchedFields = matched,
            unmatchedFields = EXPECTED_FIELDS - matched.toSet(),
            unmatchedKeys = parseCandidateKeys(root),
            reason = if (reading == null) "rsc_no_usage" else null,
        )
    }

    private fun parsePassive(root: JsonObject, capturedAtMs: Long): QuotaParseResult {
        val weeklyPercent = parseStrictPercent(root["weeklyFreePercent"])
        val rawText = parseNonBlankString(root["bonusRawText"])
            ?: parseNonBlankString(root["bonusText"])
        val textBonus = parseBonusText(rawText)
        val usedPercent = parseStrictPercent(root["bonusUsedPercent"])
            ?: parseStrictPercent(root["additionalUsedPercent"])
            ?: parseStrictPercent(root["bonus_used_percent"])
        val bonusPercent = parseStrictPercent(root["bonusPercentRemaining"])
            ?: parseStrictPercent(root["bonusRemainingPercent"])
            ?: usedPercent?.let { (100 - it).coerceIn(0, 100) }
            ?: textBonus.percentRemaining
        val bonusValue = parseStrictDouble(root["bonusRemainingValue"])?.takeIf { it >= 0.0 }
            ?: textBonus.value
        val bonusUnit = parseNonBlankString(root["bonusUnitLabel"]) ?: textBonus.unitLabel
        val bonusLeft = parseNonBlankString(root["bonusLeftText"])
            ?: parseNonBlankString(root["bonusLeft"])
            ?: textBonus.leftText
        val bonusNever = parseStrictBool(root["bonusNeverExpires"])
            ?: parseStrictBool(root["neverExpires"])
            ?: textBonus.neverExpires
        val rawBonus = if (bonusPercent != null || bonusLeft != null) {
            QuotaBonusFormatter.compose(bonusPercent, bonusLeft, bonusValue, bonusUnit, bonusNever)
        } else {
            rawText
        }
        val structuredBonus = bonusPercent != null || bonusLeft != null
        val explicitItems = parseAttributionItems(root["items"])
        val hasBonusItem = explicitItems.any {
            it.bucketKind == QuotaBucketKind.ADDITIONAL || it.bucketKind == QuotaBucketKind.BONUS
        }
        val items = if (structuredBonus && !hasBonusItem) {
            explicitItems + QuotaAttributionItem(
                bucketKind = QuotaBucketKind.ADDITIONAL,
                label = bonusLabel(bonusNever),
                remainingValue = bonusValue,
                unitLabel = bonusLeft ?: bonusUnit,
                percentRemaining = bonusPercent,
            )
        } else {
            explicitItems
        }

        val matched = buildList {
            if (weeklyPercent != null) add("weeklyFreePercent")
            if (bonusValue != null || rawBonus != null || bonusPercent != null || bonusLeft != null) {
                add("bonusRemainingValue")
            }
            if (parseStrictUtcEpochMs(root["resetAtUtcMs"], root["resetAtIso"]) != null) add("resetAtUtcMs")
            if (items.isNotEmpty()) add("items")
        }
        if (weeklyPercent == null && bonusValue == null && rawBonus == null && items.isEmpty()) {
            return QuotaParseResult(
                null,
                matchedFields = emptyList(),
                unmatchedFields = EXPECTED_FIELDS,
                unmatchedKeys = parseCandidateKeys(root),
                reason = "parse_empty",
            )
        }

        return QuotaParseResult(
            reading = ParsedQuotaReading(
                weeklyFreePercent = weeklyPercent,
                bonusRemainingValue = bonusValue,
                bonusUnitLabel = bonusUnit,
                bonusRawText = rawBonus,
                bonusPercentRemaining = bonusPercent,
                bonusLeftText = bonusLeft,
                bonusNeverExpires = bonusNever,
                resetAtUtcMs = parseStrictUtcEpochMs(root["resetAtUtcMs"], root["resetAtIso"]),
                attributionItems = items,
                capturedAtMs = capturedAtMs,
            ),
            matchedFields = matched,
            unmatchedFields = EXPECTED_FIELDS - matched.toSet(),
            unmatchedKeys = parseCandidateKeys(root),
            reason = null,
        )
    }

    private fun bonusLabel(neverExpires: Boolean): String =
        if (neverExpires) "Additional tokens · Never expires" else "Additional tokens"

    private data class BonusText(
        val percentRemaining: Int? = null,
        val leftText: String? = null,
        val value: Double? = null,
        val unitLabel: String? = null,
        val neverExpires: Boolean = false,
    )

    private fun parseBonusText(text: String?): BonusText {
        if (text.isNullOrBlank()) return BonusText()
        val used = USED_PERCENT.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..100 }
        val remaining = used?.let { (100 - it).coerceIn(0, 100) }
            ?: REMAINING_PERCENT.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..100 }
        val tokenMatch = TOKEN_LEFT.find(text)
        val leftFromParen = PAREN_LEFT.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        val leftText = leftFromParen ?: tokenMatch?.value?.trim()?.takeIf { it.isNotEmpty() }
        val tokenValue = tokenMatch?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
        val suffix = tokenMatch?.groupValues?.get(2)?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val unitLabel = when {
            tokenValue == null -> null
            suffix != null -> "$suffix tokens left"
            else -> "tokens left"
        }
        return BonusText(
            percentRemaining = remaining,
            leftText = leftText,
            value = tokenValue,
            unitLabel = unitLabel,
            neverExpires = NEVER_EXPIRES.containsMatchIn(text),
        )
    }

    private fun parseCandidateKeys(root: JsonObject): List<String> {
        val array = root["candidateKeys"] as? JsonArray ?: root["schemaKeys"] as? JsonArray ?: return emptyList()
        return QuotaSchemaKeys.sanitize(
            array.mapNotNull { element -> (element as? JsonPrimitive)?.contentOrNull },
        )
    }

    private fun isAllowedOrigin(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "muse.ai" || host.endsWith(".muse.ai")
    }

    private fun parseStrictBool(element: JsonElement?): Boolean? {
        val primitive = element as? JsonPrimitive ?: return null
        return primitive.booleanOrNull
    }

    private fun parseStrictPercent(element: JsonElement?): Int? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        val intVal = primitive.intOrNull ?: return null
        return if (intVal in 0..100) intVal else null
    }

    private fun parseStrictDouble(element: JsonElement?): Double? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        val value = primitive.doubleOrNull ?: return null
        return if (value.isFinite()) value else null
    }

    private fun parseNonBlankString(element: JsonElement?): String? {
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun parseResetRaw(element: JsonElement?): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) {
            val text = primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            text.toLongOrNull()?.let { return normalizeEpoch(it) }
            return parseIsoReset(text)
        }
        val raw = primitive.longOrNull ?: primitive.doubleOrNull?.toLong() ?: return null
        return normalizeEpoch(raw)
    }

    private fun parseStrictUtcEpochMs(epochEl: JsonElement?, isoEl: JsonElement?): Long? {
        val epochPrimitive = epochEl as? JsonPrimitive
        if (epochPrimitive != null && !epochPrimitive.isString) {
            val raw = epochPrimitive.longOrNull ?: epochPrimitive.doubleOrNull?.toLong()
            if (raw != null) {
                normalizeEpoch(raw)?.let { return it }
            }
        }
        val isoText = parseNonBlankString(isoEl) ?: return null
        return parseIsoReset(isoText)
    }

    private fun normalizeEpoch(raw: Long): Long? = when {
        raw in 1_000_000_000L..99_999_999_999L -> raw * 1_000L
        raw >= 100_000_000_000L -> raw
        else -> null
    }

    private fun parseIsoReset(text: String): Long? =
        runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()

    private fun formatNumber(value: Double): String =
        if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    private fun parseAttributionItems(element: JsonElement?): List<QuotaAttributionItem> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { entry ->
            val obj = entry as? JsonObject ?: return@mapNotNull null
            val bucketName = parseNonBlankString(obj["bucket"])?.uppercase() ?: return@mapNotNull null
            val bucketKind = when (bucketName) {
                "FREE_WEEKLY" -> QuotaBucketKind.FREE_WEEKLY
                "BONUS" -> QuotaBucketKind.BONUS
                "ADDITIONAL" -> QuotaBucketKind.ADDITIONAL
                else -> return@mapNotNull null
            }
            val label = parseNonBlankString(obj["label"]) ?: return@mapNotNull null
            QuotaAttributionItem(
                bucketKind = bucketKind,
                label = label,
                remainingValue = parseStrictDouble(obj["remainingValue"])?.takeIf { it >= 0.0 },
                limitValue = parseStrictDouble(obj["limitValue"])?.takeIf { it >= 0.0 },
                unitLabel = parseNonBlankString(obj["unitLabel"]),
                percentRemaining = parseStrictPercent(obj["percentRemaining"]),
                isEstimated = false,
            )
        }
    }
}
