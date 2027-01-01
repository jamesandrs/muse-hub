package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExitTrace(
    val ip: String,
    val countryCode: String,
    val colo: String,
    val httpVersion: String,
    val warpOn: Boolean,
)

object TraceVerifier {
    const val TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"
    val TRACE_URLS: List<String> = listOf(TRACE_URL, "https://1.1.1.1/cdn-cgi/trace")

    fun parse(raw: String): AppResult<ExitTrace> {
        val map = raw.lineSequence()
            .mapNotNull { line ->
                val eq = line.indexOf("=")
                if (eq <= 0) null else line.substring(0, eq).trim().lowercase() to line.substring(eq + 1).trim()
            }
            .toMap()
        val loc = map["loc"]?.uppercase()
        if (loc.isNullOrBlank() || !loc.matches(Regex("[A-Z]{2}"))) {
            return AppResult.Failure(AppError.Network("Trace response missing valid country code"))
        }
        return AppResult.Success(
            ExitTrace(
                ip = map["ip"].orEmpty(),
                countryCode = loc,
                colo = map["colo"].orEmpty().uppercase(),
                httpVersion = map["http"].orEmpty().lowercase(),
                warpOn = map["warp"]?.lowercase() in setOf("on", "plus"),
            ),
        )
    }

    suspend fun probeThroughLocalProxy(
        host: String = "127.0.0.1",
        port: Int,
        proxyType: Proxy.Type = Proxy.Type.HTTP,
        timeoutMs: Int = 15_000,
        traceUrls: List<String> = TRACE_URLS,
    ): AppResult<Pair<ExitTrace, Int>> = withContext(Dispatchers.IO) {
        val proxy = if (proxyType == Proxy.Type.DIRECT) Proxy.NO_PROXY else Proxy(proxyType, InetSocketAddress(host, port))
        var lastError: AppError? = null
        for (traceUrl in traceUrls) {
            val startNs = System.nanoTime()
            val conn = (URL(traceUrl).openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
            }
            try {
                conn.connect()
                if (conn.responseCode !in 200..299) {
                    lastError = AppError.Network("Trace HTTP ${conn.responseCode}")
                    continue
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                when (val parsed = parse(text)) {
                    is AppResult.Success -> return@withContext AppResult.Success(parsed.value to rttMs)
                    is AppResult.Failure -> lastError = parsed.error
                }
            } catch (e: Exception) {
                lastError = AppError.Network("Trace probe failed: ${e.javaClass.simpleName}")
            } finally {
                conn.disconnect()
            }
        }
        AppResult.Failure(lastError ?: AppError.Network("Trace probe failed"))
    }
}
