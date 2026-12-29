package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.TunnelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyUriParserTest {
    @Test fun parsesFullProxyUrlsWithEncodedAuthAndRedactsPassword() {
        val s5 = (ProxyUriParser.parse("socks5://alice:p%40ss@1.2.3.4:1080") as AppResult.Success).value
        assertEquals(TunnelKind.SOCKS5, s5.kind)
        assertEquals("1.2.3.4", s5.host)
        assertEquals(1080, s5.port)
        assertEquals("alice", s5.username)
        assertEquals("p@ss", s5.password)
        assertFalse(s5.toRedactedString().contains("p@ss"))

        val http = (ProxyUriParser.parse("http://proxy.example.com:8080") as AppResult.Success).value
        assertEquals(TunnelKind.HTTP, http.kind)
        assertNull(http.username)
        assertNull(http.password)

        val https = (ProxyUriParser.parse("https://u:sec@edge.host.io:443") as AppResult.Success).value
        assertEquals(TunnelKind.HTTPS, https.kind)
        assertEquals(443, https.port)
    }

    @Test fun parsesShorthandHostPortAndUserPassFormats() {
        val auth = (ProxyUriParser.parse("198.51.100.7:1080:bob:myPass123", defaultKind = TunnelKind.SOCKS5) as AppResult.Success).value
        assertEquals(TunnelKind.SOCKS5, auth.kind)
        assertEquals("198.51.100.7", auth.host)
        assertEquals(1080, auth.port)
        assertEquals("bob", auth.username)
        assertEquals("myPass123", auth.password)

        val bare = (ProxyUriParser.parse("127.0.0.1:7890", defaultKind = TunnelKind.HTTP) as AppResult.Success).value
        assertEquals(TunnelKind.HTTP, bare.kind)
        assertEquals(7890, bare.port)
        assertNull(bare.password)
    }

    @Test fun rejectsInvalidSchemesPortsAndHosts() {
        listOf("", "ftp://1.2.3.4:21", "1.2.3.4:0", "1.2.3.4:70000", "1.2.3.4:abc", "socks5://:1080", "bad host:8080", "1.2.3.4:80\nX").forEach { bad ->
            assertTrue("Expected rejection for [$bad]", ProxyUriParser.parse(bad) is AppResult.Failure)
        }
    }
}
