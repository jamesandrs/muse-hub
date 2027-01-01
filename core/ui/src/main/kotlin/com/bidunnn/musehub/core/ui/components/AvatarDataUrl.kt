package com.bidunnn.musehub.core.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AvatarDataUrl {
    private val dataUrlRegex = Regex("""^data:image/[a-zA-Z0-9.+-]+;base64,(.+)$""")
    private val base64Regex = Regex("""^[A-Za-z0-9+/]+={0,2}$""")

    fun parse(dataUrl: String?): String? {
        val trimmed = dataUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val payload = dataUrlRegex.matchEntire(trimmed)?.groupValues?.get(1) ?: return null
        if (!base64Regex.matches(payload)) return null
        return payload
    }

    fun decodeOrNull(dataUrl: String?): ImageBitmap? = runCatching {
        val payload = parse(dataUrl) ?: return null
        val bytes = Base64.decode(payload, Base64.DEFAULT)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        bitmap.asImageBitmap()
    }.getOrNull()
}

object AvatarLocalCache {
    private const val MAX_ENTRIES = 16
    private val lock = Any()
    private val cache = object : LruCache<String, ImageBitmap>(MAX_ENTRIES) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = 1
    }

    suspend fun load(localPath: String?, cacheKey: String?): ImageBitmap? {
        val path = localPath?.trim().orEmpty()
        if (path.isEmpty()) return null
        val key = "$path:${cacheKey.orEmpty()}"
        synchronized(lock) { cache.get(key)?.let { return it } }
        val decoded = withContext(Dispatchers.IO) {
            val file = File(path)
            if (!file.isFile || file.length() <= 0L) return@withContext null
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@withContext null
            runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } ?: return null
        synchronized(lock) { cache.put(key, decoded) }
        return decoded
    }

    suspend fun loadDataUrl(dataUrl: String?): ImageBitmap? {
        if (dataUrl.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) { AvatarDataUrl.decodeOrNull(dataUrl) }
    }

    fun clear() {
        synchronized(lock) { cache.evictAll() }
    }
}
