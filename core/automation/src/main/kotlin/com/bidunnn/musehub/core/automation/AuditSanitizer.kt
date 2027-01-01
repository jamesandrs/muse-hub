package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.common.SecretRedactor

object AuditSanitizer {
    private val CONTENT_BLOCK_RE = Regex("""(?is)\bcontent\s*:\s*.*""")
    private val CONTROL_WS_RE = Regex("""[\u0000-\u001F\u007F]+""")
    private val MULTI_SPACE_RE = Regex("""\s+""")
    private val HOST_RE = Regex("""^(?=.{1,253}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$""")
    private val FILE_EXT_TLDS = setOf(
        "md", "txt", "json", "js", "ts", "py", "html", "css", "png", "jpg", "jpeg",
        "pdf", "zip", "yml", "yaml", "toml", "sh", "rs", "kt",
    )
    private const val MAX_PATH_LEN = 240

    fun sanitizeText(raw: String?, maxLen: Int = 240): String? {
        if (raw == null) return null
        var text = SecretRedactor.redact(raw)
        text = CONTENT_BLOCK_RE.replace(text, "")
        text = CONTROL_WS_RE.replace(text, " ")
        text = MULTI_SPACE_RE.replace(text, " ").trim()
        if (text.isEmpty()) return null
        return if (text.length > maxLen) text.take(maxLen) else text
    }

    fun sanitizePath(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalized = trimmed.replace('\\', '/')
        if (normalized.startsWith("/")) return null
        val segments = normalized.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty() || segments.any { it == ".." }) return null
        val path = segments.joinToString("/")
        return if (path.length > MAX_PATH_LEN) null else path
    }

    fun sanitizeHost(raw: String?): String? {
        val host = raw?.trim()?.lowercase()?.trimEnd('.') ?: return null
        if (!HOST_RE.matches(host)) return null
        val tld = host.substringAfterLast('.')
        if (tld in FILE_EXT_TLDS) return null
        return host
    }

    fun redactSummary(raw: String?): String? = sanitizeText(raw)
}
