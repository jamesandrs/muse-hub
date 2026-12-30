package com.bidunnn.musehub.core.security

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object AesGcmVaultCodec {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128
    private const val MIN_TAG_BYTES = 16
    private val MAGIC = byteArrayOf(0x4D, 0x48, 0x56, 0x31) // MHV1
    private val AAD = "musehub-secret-vault-v1".toByteArray(Charsets.UTF_8)

    fun encrypt(key: SecretKey, plaintext: ByteArray, customAad: ByteArray = AAD): ByteArray {
        // AndroidKeyStore keys require randomized encryption; let Cipher/Keystore generate the IV.
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        require(iv.size == IV_LENGTH_BYTES) { "Unexpected AES-GCM IV length" }
        cipher.updateAAD(customAad)
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(MAGIC.size + iv.size + ciphertext.size).also { out ->
            MAGIC.copyInto(out, 0)
            iv.copyInto(out, MAGIC.size)
            ciphertext.copyInto(out, MAGIC.size + iv.size)
        }
    }

    fun decrypt(key: SecretKey, blob: ByteArray, customAad: ByteArray = AAD): AppResult<ByteArray> {
        val minSize = MAGIC.size + IV_LENGTH_BYTES + MIN_TAG_BYTES
        if (blob.size < minSize) {
            return AppResult.Failure(AppError.Security("Corrupt vault payload"))
        }
        if (!blob.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
            return AppResult.Failure(AppError.Security("Invalid vault header"))
        }
        val iv = blob.copyOfRange(MAGIC.size, MAGIC.size + IV_LENGTH_BYTES)
        val ciphertext = blob.copyOfRange(MAGIC.size + IV_LENGTH_BYTES, blob.size)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            cipher.updateAAD(customAad)
            AppResult.Success(cipher.doFinal(ciphertext))
        } catch (_: GeneralSecurityException) {
            AppResult.Failure(AppError.Security("Vault authentication failed"))
        }
    }
}
