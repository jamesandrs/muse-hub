package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.TunnelKind
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalProxyRelayTest {
    @Test fun forwardsHttpConnectAndReports407AuthFailure() {
        val crlf = "${13.toChar()}${10.toChar()}"
        val mockUpstream = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread {
            try {
                while (!mockUpstream.isClosed) {
                    mockUpstream.accept().use { s ->
                        val req = s.getInputStream().bufferedReader().readLine().orEmpty()
                        if (req.startsWith("CONNECT ")) {
                            s.getOutputStream().write("HTTP/1.1 407 Proxy Auth Required${crlf}${crlf}".toByteArray())
                            s.getOutputStream().flush()
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        var authErr: String? = null
        val relay = LocalProxyRelay(
            upstream = ParsedProxy(TunnelKind.HTTP, "127.0.0.1", mockUpstream.localPort, "u", "bad"),
            onAuthFailure = { authErr = it },
        )
        try {
            val ep = (relay.start() as AppResult.Success).value
            assertTrue(ep.port in 1..65535)
            Socket("127.0.0.1", ep.port).use { c ->
                c.getOutputStream().write("CONNECT example.com:443 HTTP/1.1${crlf}Host: example.com:443${crlf}${crlf}".toByteArray())
                c.getOutputStream().flush()
                val line = c.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue("Expected 407 from relay, got [$line]", line.contains("407"))
            }
            assertEquals("Upstream proxy rejected credentials (HTTP 407)", authErr)
        } finally {
            relay.close()
            mockUpstream.close()
            serverThread.join(1_000)
        }
    }

    @Test fun forwardsNonConnectUpgradeWithoutInnerConnect() {
        val crlf = "${13.toChar()}${10.toChar()}"
        val mockUpstream = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        var sawConnect = false
        var sawUpgrade = false
        var firstLine = ""
        val serverThread = thread {
            try {
                while (!mockUpstream.isClosed) {
                    mockUpstream.accept().use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        firstLine = reader.readLine().orEmpty()
                        if (firstLine.startsWith("CONNECT ")) sawConnect = true
                        var line: String?
                        while (true) {
                            line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.contains("Upgrade: websocket")) sawUpgrade = true
                        }
                        if (!firstLine.startsWith("CONNECT ")) {
                            s.getOutputStream().write(("HTTP/1.1 101 Switching Protocols${crlf}Upgrade: websocket${crlf}${crlf}").toByteArray())
                            s.getOutputStream().flush()
                        }
                        val echo = reader.readLine().orEmpty()
                        s.getOutputStream().write(("up-frame ${echo}${crlf}").toByteArray())
                        s.getOutputStream().flush()
                    }
                }
            } catch (_: Exception) {}
        }
        val relay = LocalProxyRelay(upstream = ParsedProxy(TunnelKind.HTTP, "127.0.0.1", mockUpstream.localPort))
        try {
            val ep = (relay.start() as AppResult.Success).value
            Socket("127.0.0.1", ep.port).use { c ->
                c.getOutputStream().write(("GET http://example.test/ws HTTP/1.1${crlf}Host: example.test${crlf}Upgrade: websocket${crlf}${crlf}").toByteArray())
                c.getOutputStream().flush()
                val status = c.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue("Expected 101 from relay, got [$status]", status.contains("101"))
                c.getOutputStream().write(("hello${crlf}").toByteArray())
                c.getOutputStream().flush()
                val frame = c.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue("Expected echoed frame, got [$frame]", frame.contains("up-frame hello"))
            }
            assertFalse("relay must not send inner CONNECT for non-CONNECT", sawConnect)
            assertTrue("upgrade header must reach upstream", sawUpgrade)
            assertEquals("GET http://example.test/ws HTTP/1.1", firstLine)
        } finally {
            relay.close()
            mockUpstream.close()
            serverThread.join(1_000)
        }
    }

    @Test fun keepsUpgradedStreamAliveAfterIdle() {
        val crlf = "${13.toChar()}${10.toChar()}"
        val mockUpstream = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread {
            try {
                while (!mockUpstream.isClosed) {
                    mockUpstream.accept().use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        reader.readLine()
                        while (true) { val l = reader.readLine() ?: break; if (l.isEmpty()) break }
                        s.getOutputStream().write(("HTTP/1.1 101 Switching Protocols${crlf}${crlf}").toByteArray())
                        s.getOutputStream().flush()
                        Thread.sleep(250L)
                        s.getOutputStream().write(("late-frame${crlf}").toByteArray())
                        s.getOutputStream().flush()
                        val ping = reader.readLine().orEmpty()
                        s.getOutputStream().write(("pong ${ping}${crlf}").toByteArray())
                        s.getOutputStream().flush()
                    }
                }
            } catch (_: Exception) {}
        }
        val relay = LocalProxyRelay(
            upstream = ParsedProxy(TunnelKind.HTTP, "127.0.0.1", mockUpstream.localPort),
            headerTimeoutMs = 1_000,
            establishedReadTimeoutMs = 0,
        )
        try {
            val ep = (relay.start() as AppResult.Success).value
            Socket("127.0.0.1", ep.port).use { c ->
                c.getOutputStream().write(("GET http://example.test/ws HTTP/1.1${crlf}Host: example.test${crlf}Upgrade: websocket${crlf}${crlf}").toByteArray())
                c.getOutputStream().flush()
                val status = c.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue("Expected 101 from relay, got [$status]", status.contains("101"))
                val frame = c.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue("late frame must arrive after idle gap, got [$frame]", frame.contains("late-frame"))
                c.getOutputStream().write(("still-alive${crlf}").toByteArray())
                c.getOutputStream().flush()
                val pong = c.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue("stream must stay open after idle, got [$pong]", pong.contains("pong still-alive"))
            }
        } finally {
            relay.close()
            mockUpstream.close()
            serverThread.join(1_000)
        }
    }
}

class LocalProxyRelayCorrectnessTest {
    private val crlf = "${13.toChar()}${10.toChar()}"

    private fun readExact(inp: java.io.InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var off = 0
        while (off < count) {
            val n = inp.read(out, off, count - off)
            if (n <= 0) error("EOF")
            off += n
        }
        return out
    }

    private fun readHeaderBlock(inp: java.io.InputStream): String {
        val buf = java.io.ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = inp.read()
            if (b < 0) break
            buf.write(b)
            state = when {
                state == 0 && b == 13 -> 1
                state == 1 && b == 10 -> 2
                state == 2 && b == 13 -> 3
                state == 3 && b == 10 -> break
                b == 13 -> 1
                else -> 0
            }
        }
        return buf.toString(Charsets.ISO_8859_1)
    }

    @Test fun oversizedHeaderReturns431InsteadOfSilentClose() {
        val relay = LocalProxyRelay(upstream = ParsedProxy(TunnelKind.HTTP, "127.0.0.1", 1))
        try {
            val ep = (relay.start() as AppResult.Success).value
            Socket("127.0.0.1", ep.port).use { c ->
                c.soTimeout = 3_000
                val out = c.getOutputStream()
                out.write("GET http://example.test/ HTTP/1.1${crlf}".toByteArray())
                val filler = "X-Filler: " + "a".repeat(100) + crlf
                repeat(200) { out.write(filler.toByteArray()) }
                out.flush()
                val line = c.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue("Expected 431, got [$line]", line.contains("431"))
            }
        } finally {
            relay.close()
        }
    }

    @Test fun connectToIpv6LiteralSendsBracketedAuthority() {
        val mockUpstream = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        var firstLine = ""
        val serverThread = thread {
            try {
                mockUpstream.accept().use { s ->
                    val req = readHeaderBlock(s.getInputStream())
                    firstLine = req.lineSequence().firstOrNull().orEmpty()
                    s.getOutputStream().write("HTTP/1.1 200 Connection Established${crlf}${crlf}".toByteArray())
                    s.getOutputStream().flush()
                    Thread.sleep(150)
                }
            } catch (_: Exception) {}
        }
        val relay = LocalProxyRelay(upstream = ParsedProxy(TunnelKind.HTTP, "127.0.0.1", mockUpstream.localPort))
        try {
            val ep = (relay.start() as AppResult.Success).value
            Socket("127.0.0.1", ep.port).use { c ->
                c.soTimeout = 3_000
                c.getOutputStream().write("CONNECT [::1]:443 HTTP/1.1${crlf}Host: [::1]:443${crlf}${crlf}".toByteArray())
                c.getOutputStream().flush()
                val status = c.getInputStream().bufferedReader().readLine().orEmpty()
                assertTrue("Expected 200 from relay, got [$status]", status.contains("200"))
            }
            serverThread.join(2_000)
            assertEquals("CONNECT [::1]:443 HTTP/1.1", firstLine)
        } finally {
            relay.close()
            mockUpstream.close()
            serverThread.join(1_000)
        }
    }

    @Test fun httpsAbsoluteFormUsesPort443AndOriginFormOverSocks5() {
        val mockSocks = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        var capturedHost = ""
        var capturedPort = -1
        var capturedFirst = ""
        var capturedConnClose = false
        val serverThread = thread {
            try {
                mockSocks.accept().use { s ->
                    val inp = s.getInputStream()
                    val out = s.getOutputStream()
                    val greeting = readExact(inp, 2)
                    readExact(inp, greeting[1].toInt() and 0xFF)
                    out.write(byteArrayOf(0x05, 0x00))
                    out.flush()
                    val hdr = readExact(inp, 4)
                    if ((hdr[3].toInt() and 0xFF) == 0x03) {
                        val len = inp.read()
                        capturedHost = readExact(inp, len).toString(Charsets.US_ASCII)
                        val p = readExact(inp, 2)
                        capturedPort = ((p[0].toInt() and 0xFF) shl 8) or (p[1].toInt() and 0xFF)
                    }
                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    out.flush()
                    val req = readHeaderBlock(inp)
                    capturedFirst = req.lineSequence().firstOrNull().orEmpty()
                    capturedConnClose = req.lowercase().contains("connection: close")
                    out.write("HTTP/1.1 200 OK${crlf}Content-Length: 2${crlf}Connection: close${crlf}${crlf}ok".toByteArray())
                    out.flush()
                }
            } catch (_: Exception) {}
        }
        val relay = LocalProxyRelay(upstream = ParsedProxy(TunnelKind.SOCKS5, "127.0.0.1", mockSocks.localPort))
        try {
            val ep = (relay.start() as AppResult.Success).value
            Socket("127.0.0.1", ep.port).use { c ->
                c.soTimeout = 3_000
                c.getOutputStream().write("GET https://example.test/path?q=1 HTTP/1.1${crlf}Host: example.test${crlf}${crlf}".toByteArray())
                c.getOutputStream().flush()
                val response = c.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
                assertTrue("Expected response, got [$response]", response.contains("200 OK"))
                assertTrue(response.endsWith("ok"))
            }
            serverThread.join(2_000)
            assertEquals("example.test", capturedHost)
            assertEquals(443, capturedPort)
            assertEquals("GET /path?q=1 HTTP/1.1", capturedFirst)
            assertTrue("SOCKS5 rewritten request must force Connection: close", capturedConnClose)
        } finally {
            relay.close()
            mockSocks.close()
            serverThread.join(1_000)
        }
    }

    @Test fun propagatesClientHalfCloseToUpstream() {
        val mockUpstream = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread {
            try {
                mockUpstream.accept().use { s ->
                    val inp = s.getInputStream()
                    val out = s.getOutputStream()
                    readHeaderBlock(inp)
                    val drain = ByteArray(256)
                    while (inp.read(drain) >= 0) { /* wait for client EOF */ }
                    out.write("HTTP/1.1 200 OK${crlf}Content-Length: 2${crlf}Connection: close${crlf}${crlf}ok".toByteArray())
                    out.flush()
                }
            } catch (_: Exception) {}
        }
        val relay = LocalProxyRelay(upstream = ParsedProxy(TunnelKind.HTTP, "127.0.0.1", mockUpstream.localPort))
        try {
            val ep = (relay.start() as AppResult.Success).value
            Socket("127.0.0.1", ep.port).use { c ->
                c.soTimeout = 3_000
                c.getOutputStream().write("GET http://example.test/hc HTTP/1.1${crlf}Host: example.test${crlf}${crlf}".toByteArray())
                c.getOutputStream().flush()
                c.shutdownOutput()
                val response = c.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
                assertTrue("Expected 200 after half-close, got [$response]", response.contains("200 OK"))
                assertTrue(response.endsWith("ok"))
            }
            serverThread.join(2_000)
        } finally {
            relay.close()
            mockUpstream.close()
            serverThread.join(1_000)
        }
    }

    @Test fun closeTerminatesActiveConnections() {
        val mockUpstream = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val forwarded = java.util.concurrent.CountDownLatch(1)
        val serverThread = thread {
            try {
                mockUpstream.accept().use { s ->
                    val inp = s.getInputStream()
                    readHeaderBlock(inp)
                    forwarded.countDown()
                    while (inp.read() >= 0) { /* hold open until relay closes */ }
                }
            } catch (_: Exception) {}
        }
        val relay = LocalProxyRelay(upstream = ParsedProxy(TunnelKind.HTTP, "127.0.0.1", mockUpstream.localPort))
        try {
            val ep = (relay.start() as AppResult.Success).value
            Socket("127.0.0.1", ep.port).use { c ->
                c.soTimeout = 2_000
                c.getOutputStream().write("GET http://example.test/hold HTTP/1.1${crlf}Host: example.test${crlf}${crlf}".toByteArray())
                c.getOutputStream().flush()
                assertTrue("upstream never received request", forwarded.await(2, java.util.concurrent.TimeUnit.SECONDS))
                relay.close()
                val closed = try {
                    c.getInputStream().read() == -1
                } catch (_: java.io.IOException) {
                    true
                }
                assertTrue("close() must terminate active client sockets", closed)
            }
            serverThread.join(2_000)
            assertFalse("upstream socket must be closed", serverThread.isAlive)
        } finally {
            relay.close()
            mockUpstream.close()
            serverThread.join(1_000)
        }
    }
}
