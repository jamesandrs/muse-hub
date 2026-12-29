package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.TunnelKind
import java.net.URI
import java.net.URLDecoder

data class ParsedProxy(
    val kind: TunnelKind,
    val host: String,
    val port: Int,
    val username: String? = null,
    val password: String? = null,
) {
    fun toRedactedString(): String {
        val scheme = kind.name.lowercase()
        val auth = if (username != null) "$username:[REDACTED]@" else ""
        return "$scheme://$auth$host:$port"
    }
}

object ProxyUriParser {
    private val hostChars = Regex("""^[A-Za-z0-9._-]+$""")

    fun parse(raw: String, defaultKind: TunnelKind = TunnelKind.SOCKS5): AppResult<ParsedProxy> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fail("Proxy address cannot be blank")
        if (trimmed.any { it.code < 32 || it.code == 127 || it.isWhitespace() }) {
            return fail("Proxy address contains whitespace or control characters")
        }
        return if (trimmed.contains("://")) parseUrl(trimmed) else parseShorthand(trimmed, defaultKind)
    }

    private fun parseUrl(raw: String): AppResult<ParsedProxy> {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return fail("Malformed proxy URL")
        val kind = when (uri.scheme?.lowercase()) {
            "socks5", "socks5h" -> TunnelKind.SOCKS5
            "http" -> TunnelKind.HTTP
            "https" -> TunnelKind.HTTPS
            else -> return fail("Unsupported proxy scheme: ${uri.scheme}")
        }
        val host = uri.host?.trim()?.lowercase() ?: return fail("Proxy host is missing")
        if (!hostChars.matches(host)) return fail("Invalid proxy host: $host")
        val port = uri.port
        if (port !in 1..65535) return fail("Proxy port must be between 1 and 65535")
        val info = uri.rawUserInfo
        val user = info?.substringBefore(":")?.let { decode(it) }?.takeIf { it.isNotEmpty() }
        val pass = if (info != null && info.contains(":")) decode(info.substringAfter(":")) else null
        return AppResult.Success(ParsedProxy(kind, host, port, user, pass))
    }

    private fun parseShorthand(raw: String, defaultKind: TunnelKind): AppResult<ParsedProxy> {
        val parts = raw.split(":")
        if (parts.size != 2 && parts.size != 4) {
            return fail("Use host:port or host:port:user:pass or a full proxy URL")
        }
        val host = parts[0].trim().lowercase()
        if (host.isEmpty() || !hostChars.matches(host)) return fail("Invalid proxy host: $host")
        val port = parts[1].toIntOrNull() ?: return fail("Invalid proxy port: ${parts[1]}")
        if (port !in 1..65535) return fail("Proxy port must be between 1 and 65535")
        val user = if (parts.size == 4) parts[2].ifEmpty { null } else null
        val pass = if (parts.size == 4) parts[3].ifEmpty { null } else null
        return AppResult.Success(ParsedProxy(defaultKind, host, port, user, pass))
    }

    private fun decode(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
    private fun fail(msg: String): AppResult<ParsedProxy> = AppResult.Failure(AppError.Validation(msg))
}
