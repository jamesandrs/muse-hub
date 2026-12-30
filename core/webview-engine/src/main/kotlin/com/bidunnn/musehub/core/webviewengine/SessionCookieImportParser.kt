package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

data class ImportedCookie(
    val name: String,
    val value: String,
    val domain: String = ".muse.ai",
    val path: String = "/",
    val secure: Boolean = true,
    val httpOnly: Boolean = false,
    val expirationEpochSec: Long? = null,
) {
    fun targetHttpsUrl(): String {
        val host = domain.trim().trimStart(46.toChar()).ifBlank { "muse.ai" }
        return "https://$host"
    }

    fun toSetCookieHeader(): String {
        val sb = StringBuilder("$name=$value; Path=$path")
        if (domain.startsWith(".")) sb.append("; Domain=$domain")
        if (secure) sb.append("; Secure")
        if (httpOnly) sb.append("; HttpOnly")
        if (expirationEpochSec != null && expirationEpochSec > 0L) {
            sb.append("; Max-Age=").append((expirationEpochSec - (System.currentTimeMillis() / 1000L)).coerceAtLeast(60L))
        }
        return sb.toString()
    }
}

object SessionCookieImportParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val httpOnlyNames = setOf("hatch_sess", "hatch_vml", "hatch_native_auth_device", "xs", "c_user", "sessionid")

    private val sessionIdPattern = Regex("""^ses_[A-Za-z0-9._-]+$""")
    private val plainSessionPattern = Regex("""(?s)^session\s*=\s*(\S+)\s*$""")

    /** Accepts exactly `session=ses_…` or `{"session":"ses_…"}` (whitespace-tolerant). Bare `ses_…` is rejected. */
    fun parseSessionId(raw: String): AppResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return sessionFail()
        val candidate: String = when {
            trimmed.startsWith("{") -> {
                val el = try { json.parseToJsonElement(trimmed) } catch (_: Exception) { return sessionFail() }
                val obj = el as? JsonObject ?: return sessionFail()
                if (!obj.containsKey("session")) return sessionFail()
                (obj["session"] as? JsonPrimitive)?.contentOrNull ?: return sessionFail()
            }
            trimmed.startsWith("session") -> {
                plainSessionPattern.matchEntire(trimmed)?.groupValues?.getOrNull(1) ?: return sessionFail()
            }
            else -> return sessionFail()
        }
        if (!sessionIdPattern.matches(candidate)) return sessionFail()
        return AppResult.Success(candidate)
    }

    private fun sessionFail(): AppResult.Failure =
        AppResult.Failure(AppError.Validation(sessionHelp()))

    private fun sessionHelp(): String =
        "Invalid session. Paste session=ses_… or {\"session\": \"ses_…\"} (exactly one line)."

    fun parse(rawJson: String): AppResult<List<ImportedCookie>> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return fail("Session JSON is empty")
        val sessionId = parseSessionId(trimmed)
        if (sessionId is AppResult.Success) {
            return AppResult.Success(listOf(ImportedCookie(name = "hatch_sess", value = sessionId.value, domain = ".muse.ai", path = "/", secure = true, httpOnly = true)))
        }
        val looksLikeSessionAttempt = trimmed.startsWith("session") ||
            (trimmed.startsWith("{") && trimmed.contains("\"session\""))
        if (looksLikeSessionAttempt) return fail(sessionHelp())
        val root: JsonElement = try {
            json.parseToJsonElement(trimmed)
        } catch (_: Exception) {
            return fail("Invalid JSON format")
        }
        val cookies = when (root) {
            is JsonArray -> parseArray(root)
            is JsonObject -> when (val wrapped = root["cookies"]) {
                is JsonArray -> parseArray(wrapped)
                is JsonObject -> parseFlatMap(wrapped)
                else -> parseFlatMap(root)
            }
            else -> return fail("Expected JSON array or object of cookies")
        }
        return if (cookies.isEmpty()) fail("No valid cookies found in JSON") else AppResult.Success(cookies)
    }

    fun summarize(cookies: List<ImportedCookie>): String {
        val hasPrimary = cookies.any { it.name == "hatch_sess" }
        return if (hasPrimary) "Imported ${cookies.size} cookie(s) (hatch_sess found)"
        else "Imported ${cookies.size} cookie(s)"
    }

    private fun parseArray(arr: JsonArray): List<ImportedCookie> = arr.mapNotNull { el ->
        val obj = el as? JsonObject ?: return@mapNotNull null
        val name = scrub((obj["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()).ifBlank { return@mapNotNull null }
        val value = scrub((obj["value"] as? JsonPrimitive)?.contentOrNull.orEmpty())
        val domain = scrub((obj["domain"] as? JsonPrimitive)?.contentOrNull ?: ".muse.ai").ifBlank { ".muse.ai" }
        val path = scrub((obj["path"] as? JsonPrimitive)?.contentOrNull ?: "/").ifBlank { "/" }
        val secure = (obj["secure"] as? JsonPrimitive)?.booleanOrNull ?: true
        val httpOnly = (obj["httpOnly"] as? JsonPrimitive)?.booleanOrNull ?: (name in httpOnlyNames)
        val expPrim = (obj["expirationDate"] ?: obj["expires"]) as? JsonPrimitive
        val exp = expPrim?.longOrNull ?: expPrim?.doubleOrNull?.toLong()
        ImportedCookie(name, value, domain, path, secure, httpOnly, exp)
    }

    private fun parseFlatMap(obj: JsonObject): List<ImportedCookie> = obj.entries.mapNotNull { (k, v) ->
        val prim = v as? JsonPrimitive ?: return@mapNotNull null
        if (!prim.isString && prim.contentOrNull == null) return@mapNotNull null
        val name = scrub(k).ifBlank { return@mapNotNull null }
        val value = scrub(prim.contentOrNull.orEmpty())
        ImportedCookie(name, value, ".muse.ai", "/", secure = true, httpOnly = name in httpOnlyNames)
    }

    private fun scrub(raw: String): String =
        raw.substringBefore(";").replace(13.toChar().toString(), "").replace(10.toChar().toString(), "").trim()

    private fun fail(msg: String): AppResult<List<ImportedCookie>> = AppResult.Failure(AppError.Validation(msg))
}
