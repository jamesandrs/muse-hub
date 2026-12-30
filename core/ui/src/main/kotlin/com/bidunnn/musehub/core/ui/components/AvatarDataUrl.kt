package com.bidunnn.musehub.core.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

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
