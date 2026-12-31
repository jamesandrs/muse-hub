package com.bidunnn.musehub.core.common.quota

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class ResetCountdownFormatter(private val clock: Clock) {

    fun format(resetAtUtcMs: Long?): String {
        if (resetAtUtcMs == null) return UNAVAILABLE
        val remainingMs = resetAtUtcMs - clock.millis()
        if (remainingMs <= 0L) return RESET_DUE_LABEL

        val totalSeconds = remainingMs / 1_000L
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L

        return when {
            days > 0L -> String.format(Locale.US, "%dd %02dh", days, hours)
            hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
            else -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
        }
    }

    fun formatUtcDateTime(resetAtUtcMs: Long?): String {
        if (resetAtUtcMs == null) return UNAVAILABLE
        return UTC_FORMATTER.format(Instant.ofEpochMilli(resetAtUtcMs).atOffset(ZoneOffset.UTC))
    }

    fun nextTickDelayMs(resetTimestampsUtcMs: Collection<Long?>): Long? {
        val nowMs = clock.millis()
        val nearestRemaining = resetTimestampsUtcMs
            .filterNotNull()
            .map { it - nowMs }
            .filter { it > 0L }
            .minOrNull() ?: return null
        return if (nearestRemaining <= ONE_HOUR_MS) 1_000L else 60_000L
    }

    companion object {
        const val UNAVAILABLE = "—"
        const val RESET_DUE_LABEL = "Reset due · sync pending"
        private const val ONE_HOUR_MS = 3_600_000L
        private val UTC_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("MMM dd, HH:mm 'UTC'", Locale.US)
    }
}
