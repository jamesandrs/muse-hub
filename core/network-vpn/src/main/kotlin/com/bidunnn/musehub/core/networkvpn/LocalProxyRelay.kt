package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.TunnelKind
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LocalProxyRelay(
    private val upstream: ParsedProxy,
    private val requestedPort: Int = 0,
    private val onAuthFailure: ((String) -> Unit)? = null,
    private val headerTimeoutMs: Int = 20_000,
    private val establishedReadTimeoutMs: Int = 0,
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private val activeLock = Any()
    private val activeSockets = mutableSetOf<Socket>()
    private val crlf = "${13.toChar()}${10.toChar()}"

    var boundPort: Int = -1
        private set

    fun start(): AppResult<LocalProxyEndpoint> {
        if (serverSocket != null && boundPort > 0) {
            return AppResult.Success(LocalProxyEndpoint(port = boundPort))
        }
        return try {
            val loopback = InetAddress.getByName("127.0.0.1")
            val ss = ServerSocket(requestedPort, 32, loopback)
            serverSocket = ss
            boundPort = ss.localPort
            acceptJob = scope.launch {
                while (isActive && !ss.isClosed) {
                    val client = try { ss.accept() } catch (_: Exception) { break }
                    trackSocket(client)
                    launch { handleClient(client) }
                }
            }
            AppResult.Success(LocalProxyEndpoint(port = boundPort))
        } catch (e: Exception) {
            AppResult.Failure(AppError.Io("Unable to bind local relay port", e))
        }
    }

    override fun close() {
        acceptJob?.cancel()
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        boundPort = -1
        val snapshot = synchronized(activeLock) {
            val copy = activeSockets.toList()
            activeSockets.clear()
            copy
        }
        snapshot.forEach { sock ->
            try { sock.close() } catch (_: Exception) {}
        }
        scope.cancel()
    }

    private fun trackSocket(sock: Socket) {
        synchronized(activeLock) { activeSockets.add(sock) }
    }

    private fun untrackSocket(sock: Socket) {
        synchronized(activeLock) { activeSockets.remove(sock) }
    }

    private fun handleClient(client: Socket) {
        client.use { c ->
            try {
                c.soTimeout = headerTimeoutMs
                val cIn = c.getInputStream()
                val cOut = c.getOutputStream()
                val headerBytes = try {
                    readHttpHeaders(cIn)
                } catch (_: HeaderTooLargeException) {
                    cOut.write("HTTP/1.1 431 Request Header Fields Too Large${crlf}Connection: close${crlf}${crlf}".toByteArray())
                    cOut.flush()
                    return
                } ?: return
                val headerText = headerBytes.toString(Charsets.ISO_8859_1)
                val firstLine = headerText.lineSequence().firstOrNull() ?: return
                val parts = firstLine.split(" ")
                if (parts.size < 2) {
                    cOut.write("HTTP/1.1 400 Bad Request${crlf}Connection: close${crlf}${crlf}".toByteArray())
                    cOut.flush()
                    return
                }
                val method = parts[0].uppercase()
                val target = parts[1]
                val (destHost, destPort) = parseTarget(method, target) ?: run {
                    cOut.write("HTTP/1.1 400 Bad Request${crlf}Connection: close${crlf}${crlf}".toByteArray())
                    cOut.flush()
                    return
                }
                val remote = try {
                    openUpstream(method, destHost, destPort)
                } catch (e: ProxyAuthException) {
                    onAuthFailure?.invoke(e.message ?: "Proxy auth failed")
                    cOut.write("HTTP/1.1 407 Proxy Authentication Required${crlf}Connection: close${crlf}${crlf}".toByteArray())
                    cOut.flush()
                    return
                } catch (_: Exception) {
                    cOut.write("HTTP/1.1 502 Bad Gateway${crlf}Connection: close${crlf}${crlf}".toByteArray())
                    cOut.flush()
                    return
                }
                trackSocket(remote)
                remote.use { r ->
                    try {
                        val rIn = r.getInputStream()
                        val rOut = r.getOutputStream()
                        if (method == "CONNECT") {
                            cOut.write("HTTP/1.1 200 Connection Established${crlf}${crlf}".toByteArray())
                            cOut.flush()
                        } else {
                            val outgoing = when {
                                upstream.kind == TunnelKind.SOCKS5 -> rewriteOriginForm(headerBytes)
                                else -> headerBytes
                            }
                            rOut.write(outgoing)
                            rOut.flush()
                        }
                        c.soTimeout = establishedReadTimeoutMs
                        r.soTimeout = establishedReadTimeoutMs
                        val pump = scope.launch {
                            pipe(cIn, rOut)
                            try { r.shutdownOutput() } catch (_: Exception) {}
                        }
                        pipe(rIn, cOut)
                        try { c.shutdownOutput() } catch (_: Exception) {}
                        pump.cancel()
                    } finally {
                        untrackSocket(r)
                    }
                }
            } finally {
                untrackSocket(c)
            }
        }
    }

    private fun openUpstream(method: String, destHost: String, destPort: Int): Socket {
        val raw = Socket()
        val addresses = try {
            InetAddress.getAllByName(upstream.host).sortedBy { it is Inet6Address }
        } catch (e: Exception) {
            raw.close()
            throw e
        }
        var connected = false
        var lastError: Exception? = null
        for (addr in addresses) {
            try {
                raw.connect(InetSocketAddress(addr, upstream.port), 12_000)
                connected = true
                break
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (!connected) {
            raw.close()
            throw lastError ?: IllegalStateException("Unable to connect upstream proxy")
        }
        raw.soTimeout = 15_000
        return when (upstream.kind) {
            TunnelKind.SOCKS5 -> raw.also { negotiateSocks5(it, destHost, destPort) }
            TunnelKind.HTTP -> if (method == "CONNECT") raw.also { negotiateHttpConnect(it, destHost, destPort) } else raw
            TunnelKind.HTTPS -> {
                val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, upstream.host, upstream.port, true)
                if (method == "CONNECT") tls.also { negotiateHttpConnect(it, destHost, destPort) } else tls
            }
            else -> { raw.close(); error("Unsupported relay upstream: ${upstream.kind}") }
        }
    }

    private fun negotiateHttpConnect(sock: Socket, destHost: String, destPort: Int) {
        val out = sock.getOutputStream()
        val hostForHeader = if (destHost.contains(':') && !destHost.startsWith("[")) "[$destHost]" else destHost
        val sb = StringBuilder()
        sb.append("CONNECT $hostForHeader:$destPort HTTP/1.1$crlf")
        sb.append("Host: $hostForHeader:$destPort$crlf")
        if (!upstream.username.isNullOrEmpty()) {
            val creds = "${upstream.username}:${upstream.password.orEmpty()}".toByteArray(Charsets.UTF_8)
            val b64 = Base64.getEncoder().encodeToString(creds)
            sb.append("Proxy-Authorization: Basic $b64$crlf")
        }
        sb.append(crlf)
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.flush()
        val resp = readHttpHeaders(sock.getInputStream())?.toString(Charsets.ISO_8859_1).orEmpty()
        val statusLine = resp.lineSequence().firstOrNull().orEmpty()
        val code = statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: 0
        if (code == 407) {
            sock.close()
            throw ProxyAuthException("Upstream proxy rejected credentials (HTTP 407)")
        }
        if (code !in 200..299) {
            sock.close()
            throw IllegalStateException("Upstream CONNECT failed ($code)")
        }
    }

    private fun negotiateSocks5(sock: Socket, destHost: String, destPort: Int) {
        val inp = sock.getInputStream()
        val out = sock.getOutputStream()
        val hasAuth = !upstream.username.isNullOrEmpty()
        if (hasAuth) {
            out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            out.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        out.flush()
        val methodReply = readExact(inp, 2)
        if (methodReply[0].toInt() != 0x05) { sock.close(); error("Invalid SOCKS5 version") }
        when (methodReply[1].toInt() and 0xFF) {
            0x00 -> Unit
            0x02 -> {
                val u = upstream.username.orEmpty().toByteArray(Charsets.UTF_8)
                val p = upstream.password.orEmpty().toByteArray(Charsets.UTF_8)
                val auth = ByteArray(3 + u.size + p.size)
                auth[0] = 0x01; auth[1] = u.size.toByte()
                u.copyInto(auth, 2); auth[2 + u.size] = p.size.toByte()
                p.copyInto(auth, 3 + u.size)
                out.write(auth); out.flush()
                val ar = readExact(inp, 2)
                if (ar[1].toInt() != 0x00) {
                    sock.close()
                    throw ProxyAuthException("SOCKS5 authentication failed")
                }
            }
            else -> { sock.close(); throw ProxyAuthException("SOCKS5 auth method rejected") }
        }
        val hostBytes = destHost.toByteArray(Charsets.US_ASCII)
        val req = ByteArray(7 + hostBytes.size)
        req[0] = 0x05; req[1] = 0x01; req[2] = 0x00; req[3] = 0x03; req[4] = hostBytes.size.toByte()
        hostBytes.copyInto(req, 5)
        req[5 + hostBytes.size] = ((destPort shr 8) and 0xFF).toByte()
        req[6 + hostBytes.size] = (destPort and 0xFF).toByte()
        out.write(req); out.flush()
        val rep = readExact(inp, 4)
        if (rep[1].toInt() != 0x00) { sock.close(); error("SOCKS5 CONNECT failed (${rep[1].toInt()})") }
        when (rep[3].toInt() and 0xFF) {
            0x01 -> readExact(inp, 6)
            0x03 -> readExact(inp, (inp.read() and 0xFF) + 2)
            0x04 -> readExact(inp, 18)
        }
    }

    private fun parseTarget(method: String, target: String): Pair<String, Int>? {
        if (method == "CONNECT") {
            val (host, portRaw) = splitHostPort(target) ?: return null
            val port = portRaw?.toIntOrNull() ?: 443
            return if (host.isBlank() || port !in 1..65535) null else host to port
        }
        val schemeEnd = target.indexOf("://")
        val scheme = if (schemeEnd > 0) target.substring(0, schemeEnd).lowercase() else ""
        val rest = if (schemeEnd >= 0) target.substring(schemeEnd + 3) else target
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val defaultPort = if (scheme == "https") 443 else 80
        val (host, portRaw) = splitHostPort(authority) ?: return null
        val port = portRaw?.toIntOrNull() ?: defaultPort
        return if (host.isBlank() || port !in 1..65535) null else host to port
    }

    private fun splitHostPort(authority: String): Pair<String, String?>? {
        if (authority.isBlank()) return null
        if (authority.startsWith("[")) {
            val close = authority.indexOf(']')
            if (close < 0) return null
            val host = authority.substring(1, close)
            val rest = authority.substring(close + 1)
            if (rest.isEmpty()) return host to null
            if (!rest.startsWith(":")) return null
            return host to rest.substring(1)
        }
        val firstColon = authority.indexOf(':')
        val lastColon = authority.lastIndexOf(':')
        if (firstColon >= 0 && firstColon == lastColon) {
            val host = authority.substring(0, firstColon)
            val port = authority.substring(firstColon + 1)
            return host to port
        }
        if (firstColon != lastColon) {
            // Unbracketed IPv6 literal: treat whole token as host with default port.
            return authority to null
        }
        return authority to null
    }

    private fun rewriteOriginForm(headerBytes: ByteArray): ByteArray {
        val text = headerBytes.toString(Charsets.ISO_8859_1)
        val first = text.lineSequence().firstOrNull() ?: return headerBytes
        val parts = first.split(" ")
        if (parts.size < 2) return headerBytes
        val target = parts[1]
        if (!target.startsWith("http://") && !target.startsWith("https://")) return headerBytes
        val afterScheme = target.substringAfter("://")
        val slash = afterScheme.indexOf('/')
        val pathQuery = if (slash >= 0) afterScheme.substring(slash) else "/"
        val version = parts.getOrNull(2) ?: "HTTP/1.1"
        val newFirst = "${parts[0]} $pathQuery $version"
        val idx = text.indexOf(first)
        if (idx < 0) return headerBytes
        var newText = text.substring(0, idx) + newFirst + text.substring(idx + first.length)
        val headerEnd = newText.indexOf("\r\n\r\n")
        if (headerEnd >= 0) {
            var head = newText.substring(0, headerEnd)
            val tail = newText.substring(headerEnd)
            val connRegex = Regex("(?im)^Connection\\s*:.*$")
            head = if (connRegex.containsMatchIn(head)) {
                connRegex.replace(head, "Connection: close")
            } else {
                "$head\r\nConnection: close"
            }
            newText = head + tail
        }
        return newText.toByteArray(Charsets.ISO_8859_1)
    }

    private fun readHttpHeaders(inp: InputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        var state = 0
        while (buf.size() < 16 * 1024) {
            val b = inp.read()
            if (b < 0) return null
            buf.write(b)
            state = when {
                state == 0 && b == 13 -> 1
                state == 1 && b == 10 -> 2
                state == 2 && b == 13 -> 3
                state == 3 && b == 10 -> return buf.toByteArray()
                b == 13 -> 1
                else -> 0
            }
        }
        throw HeaderTooLargeException()
    }

    private fun readExact(inp: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var off = 0
        while (off < count) {
            val n = inp.read(out, off, count - off)
            if (n <= 0) error("Unexpected EOF")
            off += n
        }
        return out
    }

    private fun pipe(inp: InputStream, out: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                out.flush()
            }
        } catch (_: Exception) {}
    }

    private class ProxyAuthException(message: String) : Exception(message)
    private class HeaderTooLargeException : Exception()
}
