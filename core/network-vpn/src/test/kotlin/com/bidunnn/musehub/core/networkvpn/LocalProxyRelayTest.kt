package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.TunnelKind
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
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
}
