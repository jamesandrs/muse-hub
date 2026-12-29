package com.bidunnn.musehub.core.automation

class CooldownTracker(
    private val cardCooldownMs: Long = DEFAULT_CARD_COOLDOWN_MS,
    private val reviewBannerCooldownMs: Long = DEFAULT_REVIEW_BANNER_COOLDOWN_MS,
    private val untrustedSnoozeMs: Long = DEFAULT_UNTRUSTED_SNOOZE_MS,
) {
    private val cardTimestamps = mutableMapOf<String, Long>()
    private val bannerTimestamps = mutableMapOf<String, Long>()
    private val snoozedHosts = mutableMapOf<String, Long>()

    @Synchronized
    fun tryAcquireCard(approvalId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = cardTimestamps[approvalId]
        if (last != null && nowMs - last < cardCooldownMs) return false
        cardTimestamps[approvalId] = nowMs
        return true
    }

    @Synchronized
    fun tryExpandReviewBanner(accountId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val last = bannerTimestamps[accountId]
        if (last != null && nowMs - last < reviewBannerCooldownMs) return false
        bannerTimestamps[accountId] = nowMs
        return true
    }

    @Synchronized
    fun snoozeHost(accountId: String, host: String, nowMs: Long = System.currentTimeMillis()) {
        snoozedHosts[hostKey(accountId, host)] = nowMs + untrustedSnoozeMs
    }

    @Synchronized
    fun isHostSnoozed(accountId: String, host: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = hostKey(accountId, host)
        val until = snoozedHosts[key] ?: return false
        if (nowMs >= until) {
            snoozedHosts.remove(key)
            return false
        }
        return true
    }

    private fun hostKey(accountId: String, host: String): String = "$accountId|${host.trim().lowercase()}"

    companion object {
        const val DEFAULT_CARD_COOLDOWN_MS = 5_000L
        const val DEFAULT_REVIEW_BANNER_COOLDOWN_MS = 10_000L
        const val DEFAULT_UNTRUSTED_SNOOZE_MS = 10 * 60 * 1_000L
    }
}
