package com.bidunnn.musehub.core.common.quota

import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

object QuotaUsageParser : QuotaUsageExtractor {
    private val json = Json { ignoreUnknownKeys = true; isLenient = false }

    override fun extract(payload: QuotaRawPayload): ParsedQuotaReading? {
        if (!isAllowedOrigin(payload.originUrl)) return null
        val raw = payload.rawJson?.trim()
        if (raw.isNullOrEmpty()) return null
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return null

        val weeklyPercent = parseStrictPercent(root["weeklyFreePercent"])
        val bonusValue = parseStrictDouble(root["bonusRemainingValue"])?.takeIf { it >= 0.0 }
        val bonusUnit = parseNonBlankString(root["bonusUnitLabel"])
        val bonusRaw = parseNonBlankString(root["bonusRawText"])
        val resetMs = parseStrictUtcEpochMs(root["resetAtUtcMs"], root["resetAtIso"])
        val items = parseAttributionItems(root["items"])

        if (weeklyPercent == null && bonusValue == null && bonusRaw == null && resetMs == null && items.isEmpty()) {
            return null
        }

        return ParsedQuotaReading(
            weeklyFreePercent = weeklyPercent,
            bonusRemainingValue = bonusValue,
            bonusUnitLabel = bonusUnit,
            bonusRawText = bonusRaw,
            resetAtUtcMs = resetMs,
            attributionItems = items,
            capturedAtMs = payload.capturedAtMs,
        )
    }

    private fun isAllowedOrigin(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "muse.ai" || host.endsWith(".muse.ai")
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

    private fun parseStrictUtcEpochMs(epochEl: JsonElement?, isoEl: JsonElement?): Long? {
        val epochPrimitive = epochEl as? JsonPrimitive
        if (epochPrimitive != null && !epochPrimitive.isString) {
            epochPrimitive.longOrNull?.takeIf { it > 0L }?.let { return it }
        }
        val isoText = parseNonBlankString(isoEl) ?: return null
        return runCatching { Instant.parse(isoText).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(isoText).toInstant().toEpochMilli() }.getOrNull()
    }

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
