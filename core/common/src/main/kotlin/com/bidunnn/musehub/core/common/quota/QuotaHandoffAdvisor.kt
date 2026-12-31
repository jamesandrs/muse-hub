package com.bidunnn.musehub.core.common.quota

object QuotaHandoffAdvisor {
    const val LOW_THRESHOLD_EXCLUSIVE = QuotaRolloverEvaluator.LOW_QUOTA_THRESHOLD
    const val HEALTHY_TARGET_MIN_INCLUSIVE = QuotaRolloverEvaluator.LOW_QUOTA_THRESHOLD

    fun suggest(accounts: List<QuotaAccountCandidate>): HandoffCandidate? {
        val source = accounts
            .filter { !it.isSleeping && it.weeklyFreePercent != null && it.weeklyFreePercent in 0 until LOW_THRESHOLD_EXCLUSIVE }
            .minByOrNull { it.weeklyFreePercent!! } ?: return null
        val target = accounts
            .filter {
                it.id != source.id &&
                    !it.isSleeping &&
                    it.weeklyFreePercent != null &&
                    it.weeklyFreePercent >= HEALTHY_TARGET_MIN_INCLUSIVE
            }
            .maxByOrNull { it.weeklyFreePercent!! } ?: return null
        return HandoffCandidate(
            sourceId = source.id,
            sourceName = source.displayName,
            sourcePercent = source.weeklyFreePercent!!,
            targetId = target.id,
            targetName = target.displayName,
            targetPercent = target.weeklyFreePercent!!,
        )
    }
}
