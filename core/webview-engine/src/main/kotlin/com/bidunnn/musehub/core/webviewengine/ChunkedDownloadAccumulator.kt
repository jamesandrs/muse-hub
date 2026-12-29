package com.bidunnn.musehub.core.webviewengine

import java.io.ByteArrayOutputStream
import java.util.Base64

class ChunkedDownloadAccumulator(private val maxBytes: Int = DEFAULT_MAX_BYTES) {
    private val buffer = ByteArrayOutputStream()
    private var nextIndex = 0

    fun append(index: Int, base64Chunk: String): Result<Unit> {
        if (index != nextIndex) {
            return Result.failure(IllegalArgumentException("Out-of-order or duplicate chunk $index (expected $nextIndex)"))
        }
        val decoded = try {
            Base64.getDecoder().decode(base64Chunk)
        } catch (e: IllegalArgumentException) {
            return Result.failure(e)
        }
        if (buffer.size().toLong() + decoded.size.toLong() > maxBytes.toLong()) {
            return Result.failure(IllegalStateException("Download exceeds limit of $maxBytes bytes"))
        }
        buffer.write(decoded)
        nextIndex++
        return Result.success(Unit)
    }

    fun totalBytes(): Int = buffer.size()
    fun finish(): ByteArray = buffer.toByteArray()

    companion object {
        const val CHUNK_BYTES = 64 * 1024
        const val DEFAULT_MAX_BYTES = 50 * 1024 * 1024
    }
}
