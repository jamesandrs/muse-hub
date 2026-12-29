package com.bidunnn.musehub.core.common

object SecretRedactor {
    private const val REDACTED = "[REDACTED]"

    private val museCookieRegex = Regex("""\b(hatch_sess|hatch_native_auth_device|hatch_gw|hatch_vml)=([^;\s]+)""")
    private val authHeaderRegex = Regex("""(?i)\b(authorization|proxy-authorization)\s*:\s*(bearer|basic)\s+([^\r\n]+)""")
    private val urlCredsRegex = Regex("""([a-zA-Z][a-zA-Z0-9+.-]*://)([^:@/\s]+):([^@/\s]+)@""")
    private val kvSecretRegex = Regex("""(?i)\b(password|passwd|pass|token|secret|privatekey|private_key|warp_key|license)\s*([:=])\s*([^\s,;]+)""")
    private val warpPlusKeyRegex = Regex("""\b[A-Za-z0-9]{8}-[A-Za-z0-9]{8}-[A-Za-z0-9]{8}\b""")

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        return input
            .replace(museCookieRegex) { m -> "${m.groupValues[1]}=$REDACTED" }
            .replace(authHeaderRegex) { m -> "${m.groupValues[1]}: ${m.groupValues[2]} $REDACTED" }
            .replace(urlCredsRegex) { m -> "${m.groupValues[1]}${m.groupValues[2]}:$REDACTED@" }
            .replace(kvSecretRegex) { m -> "${m.groupValues[1]}${m.groupValues[2]}$REDACTED" }
            .replace(warpPlusKeyRegex, REDACTED)
    }
}
