package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.wireguard.crypto.KeyPair
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class WarpRegistration(
    val deviceId: String,
    val privateKey: String,
    val peerPublicKey: String,
    val addressV4: String,
    val addressV6: String?,
    val endpoint: String,
) {
    fun toWgQuickConfig(dns: String = "1.1.1.1", mtu: Int = 1280): String = buildString {
        appendLine("[Interface]")
        appendLine("PrivateKey = $privateKey")
        val addrs = if (!addressV6.isNullOrBlank()) "$addressV4/32, $addressV6/128" else "$addressV4/32"
        appendLine("Address = $addrs")
        appendLine("DNS = $dns")
        appendLine("MTU = $mtu")
        appendLine()
        appendLine("[Peer]")
        appendLine("PublicKey = $peerPublicKey")
        appendLine("AllowedIPs = 0.0.0.0/0, ::/0")
        appendLine("Endpoint = $endpoint")
    }
}

object WarpAutoRegistrar {
    private val json = Json { ignoreUnknownKeys = true }
    private val endpoints = listOf(
        "https://api.cloudflareclient.com/v0a4005/reg" to "a-6.30-4005",
        "https://api.cloudflareclient.com/v0a2158/reg" to "a-6.10-2158",
    )
    private val alnum = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"

    fun parseRegistrationResponse(rawJson: String, privateKey: String, overrideEndpoint: String? = null): AppResult<WarpRegistration> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val deviceId = root["id"]?.jsonPrimitive?.content.orEmpty().ifBlank { "warp" }
            val cfg = root["config"]?.jsonObject ?: return fail("WARP response missing config")
            val peer = cfg["peers"]?.jsonArray?.firstOrNull()?.jsonObject ?: return fail("WARP response missing peer")
            val peerPub = peer["public_key"]?.jsonPrimitive?.content.orEmpty()
            if (peerPub.isBlank()) return fail("WARP response missing peer public_key")
            val rawHost = overrideEndpoint?.takeIf { it.isNotBlank() }
                ?: peer["endpoint"]?.jsonObject?.get("host")?.jsonPrimitive?.content.orEmpty().ifBlank { "engage.cloudflareclient.com:2408" }
            val fixedEndpoint = if (rawHost.endsWith(":0") || !rawHost.contains(":")) {
                "${rawHost.substringBeforeLast(":")}:2408"
            } else rawHost
            val addrs = cfg["interface"]?.jsonObject?.get("addresses")?.jsonObject ?: return fail("WARP response missing addresses")
            val v4 = addrs["v4"]?.jsonPrimitive?.content.orEmpty().substringBefore("/")
            if (v4.isBlank()) return fail("WARP response missing IPv4 address")
            val v6 = addrs["v6"]?.jsonPrimitive?.content?.substringBefore("/")?.takeIf { it.isNotBlank() }
            AppResult.Success(WarpRegistration(deviceId, privateKey, peerPub, v4, v6, fixedEndpoint))
        } catch (_: Exception) {
            fail("Unable to parse Cloudflare WARP registration")
        }
    }

    suspend fun registerFreeAccount(overrideEndpoint: String? = null): AppResult<WarpRegistration> = withContext(Dispatchers.IO) {
        val keyPair = KeyPair()
        val priv = keyPair.privateKey.toBase64()
        val pub = keyPair.publicKey.toBase64()
        val installId = randChars(22)
        val fcmToken = "$installId:APA91b${randChars(134)}"
        val tos = Instant.now().toString()
        val body = """{"key":"$pub","install_id":"$installId","fcm_token":"$fcmToken","tos":"$tos","model":"Android","serial_number":"$installId","locale":"en_US"}"""

        var lastError = "Cloudflare WARP registration failed"
        for ((urlStr, cfVer) in endpoints) {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 12_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("User-Agent", "okhttp/3.12.1")
                setRequestProperty("CF-Client-Version", cfVer)
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                if (code in 200..299) {
                    val resp = conn.inputStream.bufferedReader().use { it.readText() }
                    val parsed = parseRegistrationResponse(resp, priv, overrideEndpoint)
                    if (parsed is AppResult.Success) return@withContext parsed
                } else {
                    lastError = "Cloudflare WARP API returned HTTP $code"
                }
            } catch (e: Exception) {
                lastError = "WARP API unreachable: ${e.javaClass.simpleName}"
            } finally {
                conn.disconnect()
            }
        }
        AppResult.Failure(AppError.Network(lastError))
    }

    private fun randChars(len: Int): String = buildString(len) {
        repeat(len) { append(alnum[Random.nextInt(alnum.length)]) }
    }

    private fun fail(msg: String): AppResult<WarpRegistration> = AppResult.Failure(AppError.Network(msg))
}
