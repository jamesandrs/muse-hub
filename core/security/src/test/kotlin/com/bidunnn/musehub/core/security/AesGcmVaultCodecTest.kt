package com.bidunnn.musehub.core.security

import com.bidunnn.musehub.core.common.AppResult
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AesGcmVaultCodecTest {

    private fun newKey(): SecretKey = KeyGenerator.getInstance("AES").run {
        init(256)
        generateKey()
    }

    @Test
    fun roundTripAndRandomizedIv() {
        val key = newKey()
        val plain = "super-secret-warp-identity".toByteArray(Charsets.UTF_8)
        val b1 = AesGcmVaultCodec.encrypt(key, plain)
        val b2 = AesGcmVaultCodec.encrypt(key, plain)
        assertFalse("IV must randomize ciphertext", b1.contentEquals(b2))
        val out = (AesGcmVaultCodec.decrypt(key, b1) as AppResult.Success).value
        assertArrayEquals(plain, out)
    }

    @Test
    fun rejectsWrongKeyTamperedPayloadAndBadAad() {
        val key = newKey()
        val otherKey = newKey()
        val blob = AesGcmVaultCodec.encrypt(key, "secret".toByteArray(Charsets.UTF_8))

        assertTrue(AesGcmVaultCodec.decrypt(otherKey, blob) is AppResult.Failure)
        assertTrue(AesGcmVaultCodec.decrypt(key, blob, "wrong-aad".toByteArray()) is AppResult.Failure)

        val flipped = blob.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        assertTrue(AesGcmVaultCodec.decrypt(key, flipped) is AppResult.Failure)

        val badHeader = blob.copyOf().also { it[0] = 0x00 }
        assertTrue(AesGcmVaultCodec.decrypt(key, badHeader) is AppResult.Failure)
        assertTrue(AesGcmVaultCodec.decrypt(key, byteArrayOf(1, 2, 3)) is AppResult.Failure)
    }
}
