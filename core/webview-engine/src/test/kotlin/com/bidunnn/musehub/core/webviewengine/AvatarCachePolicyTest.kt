package com.bidunnn.musehub.core.webviewengine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarCachePolicyTest {
    private val hour = 60 * 60 * 1_000L
    private val now = 100_000_000L

    @Test fun freshTtlSkipsRefetch() {
        assertFalse(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = true,
                source = AvatarSource.MUSE,
                sourceUrl = "https://muse.ai",
                fetchedAtMs = now - 2 * hour,
                failedAtMs = null,
                failureCount = 0,
                nowMs = now,
                forceManual = false,
            ),
        )
    }

    @Test fun staleTtlAllowsRefetch() {
        assertTrue(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = true,
                source = AvatarSource.MUSE,
                sourceUrl = "https://muse.ai",
                fetchedAtMs = now - 25 * hour,
                failedAtMs = null,
                failureCount = 0,
                nowMs = now,
                forceManual = false,
            ),
        )
    }

    @Test fun missingFileRefetchesEvenWithinTtl() {
        assertTrue(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = false,
                source = AvatarSource.MUSE,
                sourceUrl = "https://muse.ai",
                fetchedAtMs = now - 1_000L,
                failedAtMs = null,
                failureCount = 0,
                nowMs = now,
                forceManual = false,
            ),
        )
    }

    @Test fun manualResyncBypassesTtlAndBackoff() {
        assertTrue(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = true,
                source = AvatarSource.MUSE,
                sourceUrl = "https://muse.ai",
                fetchedAtMs = now - 1_000L,
                failedAtMs = now - 1_000L,
                failureCount = 5,
                nowMs = now,
                forceManual = true,
            ),
        )
    }

    @Test fun exponentialBackoffWindowProgressesAndCaps() {
        val base = AvatarCachePolicy.BACKOFF_BASE_MS
        assertFalse(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = false,
                source = AvatarSource.MUSE,
                sourceUrl = null,
                fetchedAtMs = null,
                failedAtMs = now - base + 1_000L,
                failureCount = 1,
                nowMs = now,
                forceManual = false,
            ),
        )
        assertTrue(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = false,
                source = AvatarSource.MUSE,
                sourceUrl = null,
                fetchedAtMs = null,
                failedAtMs = now - base - 1_000L,
                failureCount = 1,
                nowMs = now,
                forceManual = false,
            ),
        )
        // failureCount=3 => 4 minutes
        assertFalse(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = false,
                source = AvatarSource.MUSE,
                sourceUrl = null,
                fetchedAtMs = null,
                failedAtMs = now - 3 * base,
                failureCount = 3,
                nowMs = now,
                forceManual = false,
            ),
        )
        assertTrue(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = false,
                source = AvatarSource.MUSE,
                sourceUrl = null,
                fetchedAtMs = null,
                failedAtMs = now - 4 * base - 1_000L,
                failureCount = 3,
                nowMs = now,
                forceManual = false,
            ),
        )
        // Huge failure count caps at 6h.
        assertFalse(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = false,
                source = AvatarSource.MUSE,
                sourceUrl = null,
                fetchedAtMs = null,
                failedAtMs = now - AvatarCachePolicy.BACKOFF_MAX_MS + 1_000L,
                failureCount = 30,
                nowMs = now,
                forceManual = false,
            ),
        )
        assertTrue(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = false,
                source = AvatarSource.MUSE,
                sourceUrl = null,
                fetchedAtMs = null,
                failedAtMs = now - AvatarCachePolicy.BACKOFF_MAX_MS - 1_000L,
                failureCount = 30,
                nowMs = now,
                forceManual = false,
            ),
        )
        assertTrue(AvatarCachePolicy.backoffWindowMs(30) == AvatarCachePolicy.BACKOFF_MAX_MS)
    }

    @Test fun customAvatarIsNeverOverwrittenByAutoSync() {
        assertFalse(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = false,
                source = AvatarSource.CUSTOM,
                sourceUrl = null,
                fetchedAtMs = null,
                failedAtMs = null,
                failureCount = 0,
                nowMs = now,
                forceManual = false,
            ),
        )
        assertFalse(
            AvatarCachePolicy.shouldFetchAvatar(
                hasValidLocalFile = true,
                source = AvatarSource.CUSTOM,
                sourceUrl = "https://muse.ai",
                fetchedAtMs = null,
                failedAtMs = null,
                failureCount = 0,
                nowMs = now,
                forceManual = true,
            ),
        )
    }

    @Test fun validatesImageMagicBytesAndRejectsHtmlJsonOrEmpty() {
        assertTrue(AvatarCachePolicy.validateImageBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1)))
        assertTrue(AvatarCachePolicy.validateImageBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertTrue(AvatarCachePolicy.validateImageBytes("RIFF1234WEBPxxxx".toByteArray()))
        assertTrue(AvatarCachePolicy.validateImageBytes("GIF89a...".toByteArray()))
        assertFalse(AvatarCachePolicy.validateImageBytes(ByteArray(0)))
        assertFalse(AvatarCachePolicy.validateImageBytes("<html>blocked</html>".toByteArray()))
        assertFalse(AvatarCachePolicy.validateImageBytes("{\"error\":\"unauthorized\"}".toByteArray()))
        assertFalse(AvatarCachePolicy.validateImageBytes("RIFF1234WAVE".toByteArray()))
    }
}
