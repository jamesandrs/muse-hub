package com.bidunnn.musehub.core.backup

import com.bidunnn.musehub.core.common.AppResult
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MhbakCodecTest {

    @Test fun roundTripsAppAndProfileEnvelopesAndWipesPassphrase() {
        val json = """{"schemaVersion":1,"accounts":[]}"""
        val pw = "correct-horse-battery".toCharArray()
        val bytes = (MhbakCodec.encode(json, pw, BackupScope.APP, includeCookies = false, iterations = 100_000) as AppResult.Success).value
        assertTrue("Passphrase array must be wiped", pw.all { it == 0.toChar() })
        assertEquals(600_000, MhbakCodec.DEFAULT_ITERATIONS)
        assertEquals("MHBAK", bytes.copyOfRange(0, 5).toString(Charsets.US_ASCII))
        assertEquals(0, bytes[7].toInt())

        val decoded = (MhbakCodec.decode(bytes, "correct-horse-battery".toCharArray()) as AppResult.Success).value
        assertEquals(BackupScope.APP, decoded.scope)
        assertFalse(decoded.includeCookies)
        assertEquals(json, decoded.payloadJson)

        val profBytes = (MhbakCodec.encode(json, "pw1234".toCharArray(), BackupScope.PROFILE, includeCookies = true, iterations = 100_000) as AppResult.Success).value
        assertEquals(1, profBytes[7].toInt() and 0x01)
        val profDec = (MhbakCodec.decode(profBytes, "pw1234".toCharArray()) as AppResult.Success).value
        assertEquals(BackupScope.PROFILE, profDec.scope)
        assertTrue(profDec.includeCookies)
    }

    @Test fun rejectsWrongPassphraseTamperedHeaderAndTamperedCiphertext() {
        val bytes = (MhbakCodec.encode("{\"ok\":true}", "secret99".toCharArray(), BackupScope.APP, false, 100_000) as AppResult.Success).value
        assertTrue(MhbakCodec.decode(bytes, "wrong99".toCharArray()) is AppResult.Failure)

        val badScope = bytes.copyOf().also { it[6] = 0x02 }
        assertTrue("AAD must reject tampered scope", MhbakCodec.decode(badScope, "secret99".toCharArray()) is AppResult.Failure)

        val badFlags = bytes.copyOf().also { it[7] = 0x01 }
        assertTrue("AAD must reject tampered flags", MhbakCodec.decode(badFlags, "secret99".toCharArray()) is AppResult.Failure)

        val badBody = bytes.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        assertTrue(MhbakCodec.decode(badBody, "secret99".toCharArray()) is AppResult.Failure)
    }

    @Test fun rejectsBadMagicEmptyPassphraseAndOutOfBoundsIterations() {
        assertTrue(MhbakCodec.encode("{}", "".toCharArray(), BackupScope.APP, false, 100_000) is AppResult.Failure)
        assertTrue(MhbakCodec.encode("{}", "pw".toCharArray(), BackupScope.APP, false, 1_000) is AppResult.Failure)
        assertTrue(MhbakCodec.decode(byteArrayOf(1, 2, 3), "pw".toCharArray()) is AppResult.Failure)

        val bytes = (MhbakCodec.encode("{}", "pw".toCharArray(), BackupScope.APP, false, 100_000) as AppResult.Success).value
        val dosBytes = bytes.copyOf()
        ByteBuffer.wrap(dosBytes, 8, 4).putInt(9_000_000)
        assertTrue("Must reject DoS iteration count", MhbakCodec.decode(dosBytes, "pw".toCharArray()) is AppResult.Failure)
    }
}
