package com.bidunnn.musehub.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactorTest {

    @Test
    fun redactsMuseAuthCookies() {
        val raw = "Set-Cookie: hatch_sess=abc123SECRET; hatch_native_auth_device=dev999; hatch_gw=gw1; hatch_vml=vm2; Path=/"
        val out = SecretRedactor.redact(raw)
        assertFalse(out.contains("abc123SECRET"))
        assertFalse(out.contains("dev999"))
        assertFalse(out.contains("gw1"))
        assertFalse(out.contains("vm2"))
        assertTrue(out.contains("hatch_sess=[REDACTED]"))
    }

    @Test
    fun redactsAuthHeadersAndProxyUrlCredentials() {
        val raw = "Authorization: Bearer eyJhbGciOi.secret\nsocks5://alice:s3cr3tPass@127.0.0.1:1080\nPrivateKey = AAAA+BBBB="
        val out = SecretRedactor.redact(raw)
        assertFalse(out.contains("eyJhbGciOi.secret"))
        assertFalse(out.contains("s3cr3tPass"))
        assertFalse(out.contains("AAAA+BBBB="))
        assertTrue(out.contains("socks5://alice:[REDACTED]@127.0.0.1:1080"))
    }

    @Test
    fun redactsWarpPlusKeyButPreservesUuidsAndBenignLogs() {
        val uuid = "550e8400-e29b-41d4-a716-446655440000"
        val raw = "Profile $uuid warp=a1B2c3D4-e5F6g7H8-i9J0k1L2 rtt=18ms loc=SG"
        val out = SecretRedactor.redact(raw)
        assertTrue(out.contains(uuid))
        assertFalse(out.contains("a1B2c3D4-e5F6g7H8-i9J0k1L2"))
        assertTrue(out.contains("rtt=18ms loc=SG"))
        assertEquals("Clean status message", SecretRedactor.redact("Clean status message"))
    }
}
