package com.bidunnn.musehub.core.webviewengine

import java.net.URLDecoder

object DownloadFilenameSanitizer {
    private const val MAX_NAME_LEN = 120
    private val quoteStr = 34.toChar().toString()
    private val tickStr = 39.toChar().toString()
    private val slashBack = 92.toChar().toString()
    private val forbidden = setOf("/", slashBack, ":", "*", "?", quoteStr, "<", ">", "|")

    private val mimeExtensions = mapOf(
        "application/pdf" to "pdf",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/webp" to "webp",
        "text/csv" to "csv",
        "text/plain" to "txt",
        "text/markdown" to "md",
        "application/json" to "json",
        "video/mp4" to "mp4",
        "audio/mpeg" to "mp3",
        "application/zip" to "zip",
    )

    fun resolveFilename(
        contentDisposition: String?,
        url: String,
        mimeType: String?,
        existingNames: Set<String> = emptySet(),
    ): String {
        val raw = extractFromContentDisposition(contentDisposition)?.takeIf { it.isNotBlank() }
            ?: extractFromUrl(url)?.takeIf { it.isNotBlank() }
            ?: "muse_download"
        var cleaned = sanitize(raw)
        val ext = mimeType?.substringBefore(";")?.trim()?.lowercase()?.let { mimeExtensions[it] }
        if (cleaned == "download.bin" || cleaned == "muse_download") {
            cleaned = if (ext != null) "muse_download.$ext" else cleaned
        } else if (!cleaned.contains(".") && ext != null) {
            cleaned = "$cleaned.$ext"
        }
        return deduplicate(cleaned, existingNames)
    }

    fun sanitize(raw: String): String {
        val dotChar = 46.toChar()
        val base = raw.replace(slashBack, "/").substringAfterLast("/").replace("..", "")
        val stripped = buildString {
            for (ch in base) {
                if (ch.code >= 32 && ch.code != 127 && ch.toString() !in forbidden) append(ch)
            }
        }.trim().trimStart(dotChar)
        val safe = stripped.ifBlank { "muse_download" }
        if (safe.length <= MAX_NAME_LEN) return safe
        val dot = safe.lastIndexOf(dotChar)
        return if (dot > 0 && safe.length - dot <= 10) {
            val ext = safe.substring(dot)
            safe.substring(0, (MAX_NAME_LEN - ext.length).coerceAtLeast(1)) + ext
        } else safe.substring(0, MAX_NAME_LEN)
    }

    fun deduplicate(name: String, existing: Set<String>): String {
        if (name !in existing) return name
        val dot = name.lastIndexOf(46.toChar())
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var idx = 1
        while ("$stem ($idx)$ext" in existing) idx++
        return "$stem ($idx)$ext"
    }

    private fun extractFromContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val lower = header.lowercase()
        val starIdx = lower.indexOf("filename*=")
        if (starIdx >= 0) {
            val part = header.substring(starIdx + 10).substringBefore(";").trim()
            val marker = tickStr + tickStr
            val encoded = if (part.contains(marker)) part.substringAfter(marker) else part
            return runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
        }
        val fnIdx = lower.indexOf("filename=")
        if (fnIdx >= 0) {
            return header.substring(fnIdx + 9).substringBefore(";").trim().removeSurrounding(quoteStr)
        }
        return null
    }

    private fun extractFromUrl(url: String): String? {
        if (url.startsWith("blob:") || url.startsWith("data:")) return null
        val path = url.substringBefore("?").substringBefore("#").substringAfterLast("/")
        return if (path.isBlank()) null else runCatching { URLDecoder.decode(path, "UTF-8") }.getOrNull()
    }
}
