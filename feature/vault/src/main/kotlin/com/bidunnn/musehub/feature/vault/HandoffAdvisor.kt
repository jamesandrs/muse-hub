package com.bidunnn.musehub.feature.vault

import com.bidunnn.musehub.core.database.AccountEntity

object HandoffAdvisor {
    const val LOW_QUOTA_THRESHOLD = 20
    const val HEALTHY_TARGET_THRESHOLD = 50

    fun suggestBestTarget(source: AccountEntity, allAccounts: List<AccountEntity>): AccountEntity? {
        val srcPct = source.quotaWeeklyPercent ?: return null
        if (srcPct >= LOW_QUOTA_THRESHOLD) return null
        return allAccounts
            .filter { it.id != source.id && !it.isSleeping && (it.quotaWeeklyPercent ?: 0) >= HEALTHY_TARGET_THRESHOLD }
            .maxByOrNull { it.quotaWeeklyPercent ?: 0 }
    }

    fun buildDraft(from: AccountEntity, to: AccountEntity, contextText: String, maxChars: Int = 500): String {
        val clean = contextText.trim().replace(Regex("""\s+"""), " ")
        val trimmed = if (clean.length <= maxChars) clean else clean.take(maxChars).substringBeforeLast(" ").ifBlank { clean.take(maxChars) } + "..."
        return "Continuing from ${from.displayName} (to ${to.displayName}): $trimmed"
    }
}
