package com.bidunnn.musehub.core.automation

import java.time.Instant

data class ParsedQuota(
    val weeklyPercentRemaining: Int,
    val bonusText: String?,
    val resetAtUtcMs: Long?,
)

object QuotaParser {
    private val remainingRegex = Regex("""(?i)\b(\d{1,3})\s*%\s*(?:remaining|left)\b""")
    private val usedRegex = Regex("""(?i)\b(\d{1,3})\s*%\s*used\b""")
    private val bonusRegex = Regex("""(?i)(?:additional|bonus)\s*(?:tokens|quota)?\s*[:=-]?\s*([0-9]+(?:,[0-9]{3})*(?:\.[0-9]+)?[kKmM]?)""")
    private val isoUtcRegex = Regex("""\b(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?Z)\b""")

    fun parse(text: String?): ParsedQuota? {
        if (text.isNullOrBlank()) return null
        val pctRemaining = remainingRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..100 }
            ?: usedRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..100 }?.let { 100 - it }
            ?: return null
        val bonus = bonusRegex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        val resetMs = isoUtcRegex.find(text)?.groupValues?.get(1)?.let {
            runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
        }
        return ParsedQuota(pctRemaining, bonus, resetMs)
    }
}
