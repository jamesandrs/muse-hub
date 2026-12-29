package com.bidunnn.musehub.core.webviewengine

enum class PoolBudget(val maxWarm: Int) { LOW(2), BALANCED(3), MAX(4) }

data class WarmSlotState(
    val accountId: String,
    val lastUsedEpochMs: Long,
    val isVisible: Boolean = false,
    val isPinnedKeepAlive: Boolean = false,
    val isStreamingReply: Boolean = false,
    val isVoiceCallActive: Boolean = false,
    val isDownloading: Boolean = false,
) {
    val isProtected: Boolean
        get() = isVisible || isPinnedKeepAlive || isStreamingReply || isVoiceCallActive || isDownloading
}

object WebViewPoolPolicy {
    const val DEFAULT_IDLE_TTL_MS = 3 * 60 * 1000L

    fun recommendedBudget(totalMemBytes: Long): PoolBudget = when {
        totalMemBytes < 4_500_000_000L -> PoolBudget.LOW
        totalMemBytes < 9_000_000_000L -> PoolBudget.BALANCED
        else -> PoolBudget.MAX
    }

    fun pickEvictions(
        slots: List<WarmSlotState>,
        maxWarm: Int,
        nowEpochMs: Long,
        idleTtlMs: Long = DEFAULT_IDLE_TTL_MS,
    ): List<String> {
        val evictable = slots.filterNot { it.isProtected }.sortedBy { it.lastUsedEpochMs }
        val expired = evictable.filter { nowEpochMs - it.lastUsedEpochMs >= idleTtlMs }.map { it.accountId }.toMutableSet()
        val remaining = slots.size - expired.size
        if (remaining > maxWarm) {
            var toDrop = remaining - maxWarm
            for (slot in evictable) {
                if (toDrop <= 0) break
                if (expired.add(slot.accountId)) toDrop--
            }
        }
        return expired.toList()
    }
}
