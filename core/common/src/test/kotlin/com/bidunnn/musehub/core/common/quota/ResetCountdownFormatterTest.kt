package com.bidunnn.musehub.core.common.quota

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResetCountdownFormatterTest {

    private val baseInstant = Instant.parse("2027-03-14T06:00:00Z")
    private val clock = Clock.fixed(baseInstant, ZoneOffset.UTC)
    private val formatter = ResetCountdownFormatter(clock)

    @Test
    fun formatsDaysWithZeroPaddedHours() {
        val target = baseInstant.toEpochMilli() + ((2 * 24 + 5) * 3_600_000L) + 120_000L
        assertEquals("2d 05h", formatter.format(target))
    }

    @Test
    fun formatsHoursWithZeroPaddedMinutes() {
        val target = baseInstant.toEpochMilli() + (4 * 3_600_000L) + (12 * 60_000L) + 30_000L
        assertEquals("4h 12m", formatter.format(target))
    }

    @Test
    fun formatsMinutesAndSecondsUnderOneHour() {
        val target = baseInstant.toEpochMilli() + (18 * 60_000L) + 9_000L
        assertEquals("18m 09s", formatter.format(target))
    }

    @Test
    fun formatsUnderOneMinute() {
        val target = baseInstant.toEpochMilli() + 5_000L
        assertEquals("0m 05s", formatter.format(target))
    }

    @Test
    fun returnsDueMessageWhenResetReachedOrPassed() {
        assertEquals("Reset due · sync pending", formatter.format(baseInstant.toEpochMilli()))
        assertEquals("Reset due · sync pending", formatter.format(baseInstant.toEpochMilli() - 60_000L))
    }

    @Test
    fun returnsEmDashWhenResetTimestampNull() {
        assertEquals("—", formatter.format(null))
        assertEquals("—", formatter.formatUtcDateTime(null))
    }

    @Test
    fun isDstSafeBecauseComputedInUtc() {
        // US spring-forward day 2027-03-14: UTC difference must stay exact 24h = 1d 00h
        val target = Instant.parse("2027-03-15T06:00:00Z").toEpochMilli()
        assertEquals("1d 00h", formatter.format(target))
        assertEquals("Mar 15, 06:00 UTC", formatter.formatUtcDateTime(target))
    }

    @Test
    fun computesTickCadenceFromNearestFutureReset() {
        val now = baseInstant.toEpochMilli()
        assertNull(formatter.nextTickDelayMs(emptyList()))
        assertNull(formatter.nextTickDelayMs(listOf(null, now - 1_000L)))
        assertEquals(60_000L, formatter.nextTickDelayMs(listOf(now + 3 * 3_600_000L)))
        assertEquals(1_000L, formatter.nextTickDelayMs(listOf(now + 3 * 3_600_000L, now + 45 * 60_000L)))
    }
}
