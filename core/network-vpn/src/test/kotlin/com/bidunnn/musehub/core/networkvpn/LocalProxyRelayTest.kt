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
