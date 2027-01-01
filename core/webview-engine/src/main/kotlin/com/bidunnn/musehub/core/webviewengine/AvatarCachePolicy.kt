package com.bidunnn.musehub.core.webviewengine

enum class AvatarSource { NONE, MUSE, CUSTOM }

object AvatarCachePolicy {
    const val AVATAR_REFRESH_TTL_MS = 24 * 60 * 60 * 1_000L
    const val BACKOFF_BASE_MS = 60_000L
    const val BACKOFF_MAX_MS = 6 * 60 * 60 * 1_000L

    fun backoffWindowMs(failureCount: Int): Long {
        if (failureCount <= 0) return 0L
        val shift = (failureCount - 1).coerceAtMost(10)
        return minOf(BACKOFF_MAX_MS, BACKOFF_BASE_MS * (1L shl shift))
    }

    fun shouldFetchAvatar(
        hasValidLocalFile: Boolean,
        source: AvatarSource,
        sourceUrl: String?,
        fetchedAtMs: Long?,
        failedAtMs: Long?,
        failureCount: Int,
        nowMs: Long,
        forceManual: Boolean,
    ): Boolean {
        if (source == AvatarSource.CUSTOM) return false
        if (forceManual) return true
        if (hasValidLocalFile && fetchedAtMs != null && nowMs - fetchedAtMs in 0 until AVATAR_REFRESH_TTL_MS) {
            return false
        }
        if (failedAtMs != null && failureCount > 0) {
            val elapsed = nowMs - failedAtMs
            if (elapsed in 0 until backoffWindowMs(failureCount)) return false
        }
        return true
    }

    fun validateImageBytes(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() && bytes[5] == 0x0A.toByte() && bytes[6] == 0x1A.toByte() && bytes[7] == 0x0A.toByte()
        ) return true
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        ) return true
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) return true
        if (bytes.size >= 6) {
            val gif = String(bytes, 0, 6, Charsets.US_ASCII)
            if (gif == "GIF87a" || gif == "GIF89a") return true
        }
        return false
    }
}
