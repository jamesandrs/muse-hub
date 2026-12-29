package com.bidunnn.musehub.core.backup

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class DecodedMhbak(
    val scope: BackupScope,
    val includeCookies: Boolean,
    val payloadJson: String,
)

object MhbakCodec {
    private val MAGIC = "MHBAK".toByteArray(Charsets.US_ASCII)
    private const val FORMAT_VERSION: Byte = 0x01
    private const val FLAG_INCLUDE_COOKIES: Byte = 0x01
    const val DEFAULT_ITERATIONS = 600_000
    const val MIN_ITERATIONS = 100_000
    const val MAX_ITERATIONS = 2_000_000
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val TAG_BYTES = 16
    private const val HEADER_LEN = 5 + 1 + 1 + 1 + 4 + SALT_LEN + IV_LEN + 4 // 44 bytes
    private const val KDF = "PBKDF2WithHmacSHA256"
    private const val CIPHER_MODE = "AES/GCM/NoPadding"
    private val rng = SecureRandom()

    fun encode(
        payloadJson: String,
        passphrase: CharArray,
        scope: BackupScope,
        includeCookies: Boolean,
        iterations: Int = DEFAULT_ITERATIONS,
    ): AppResult<ByteArray> {
        try {
            if (passphrase.isEmpty() || String(passphrase).isBlank()) {
                return AppResult.Failure(AppError.Validation("Passphrase cannot be blank"))
            }
            if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
                return AppResult.Failure(AppError.Validation("KDF iterations out of safe bounds"))
            }
            val salt = ByteArray(SALT_LEN).also(rng::nextBytes)
            val iv = ByteArray(IV_LEN).also(rng::nextBytes)
            val key = deriveKey(passphrase, salt, iterations)
            val plainBytes = payloadJson.toByteArray(Charsets.UTF_8)
            val flags: Byte = if (includeCookies) FLAG_INCLUDE_COOKIES else 0x00
            val expectedCipherLen = plainBytes.size + TAG_BYTES
            val header = ByteBuffer.allocate(HEADER_LEN).apply {
                put(MAGIC)
                put(FORMAT_VERSION)
                put(scope.byteValue)
                put(flags)
                putInt(iterations)
                put(salt)
                put(iv)
                putInt(expectedCipherLen)
            }.array()
            val cipher = Cipher.getInstance(CIPHER_MODE)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(header)
            val ct = cipher.doFinal(plainBytes)
            return AppResult.Success(ByteArray(header.size + ct.size).also { out ->
                header.copyInto(out, 0)
                ct.copyInto(out, header.size)
            })
        } catch (e: GeneralSecurityException) {
            return AppResult.Failure(AppError.Security("Backup encryption failed"))
        } finally {
            Arrays.fill(passphrase, 0.toChar())
        }
    }

    fun decode(blob: ByteArray, passphrase: CharArray): AppResult<DecodedMhbak> {
        try {
            if (passphrase.isEmpty()) {
                return AppResult.Failure(AppError.Validation("Passphrase cannot be empty"))
            }
            if (blob.size < HEADER_LEN + TAG_BYTES) {
                return AppResult.Failure(AppError.Security("Backup file is truncated or corrupt"))
            }
            if (!blob.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
                return AppResult.Failure(AppError.Security("Not a valid .mhbak archive"))
            }
            val header = blob.copyOfRange(0, HEADER_LEN)
            val bb = ByteBuffer.wrap(header)
            bb.position(MAGIC.size)
            val version = bb.get()
            if (version != FORMAT_VERSION) {
                return AppResult.Failure(AppError.Unsupported("Unsupported backup format version: $version"))
            }
            val scopeByte = bb.get()
            val scope = BackupScope.entries.firstOrNull { it.byteValue == scopeByte }
                ?: return AppResult.Failure(AppError.Security("Invalid backup scope header"))
            val flags = bb.get()
            val includeCookies = (flags.toInt() and FLAG_INCLUDE_COOKIES.toInt()) != 0
            val iterations = bb.int
            if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
                return AppResult.Failure(AppError.Security("Backup KDF iterations outside allowed range"))
            }
            val salt = ByteArray(SALT_LEN).also(bb::get)
            val iv = ByteArray(IV_LEN).also(bb::get)
            val payloadLen = bb.int
            if (payloadLen < TAG_BYTES || HEADER_LEN + payloadLen != blob.size) {
                return AppResult.Failure(AppError.Security("Backup payload length mismatch"))
            }
            val ct = blob.copyOfRange(HEADER_LEN, blob.size)
            val key = deriveKey(passphrase, salt, iterations)
            val cipher = Cipher.getInstance(CIPHER_MODE)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(header)
            val plain = cipher.doFinal(ct)
            return AppResult.Success(DecodedMhbak(scope, includeCookies, plain.toString(Charsets.UTF_8)))
        } catch (_: GeneralSecurityException) {
            return AppResult.Failure(AppError.Security("Wrong passphrase or tampered backup"))
        } finally {
            Arrays.fill(passphrase, 0.toChar())
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF)
            val raw = factory.generateSecret(spec).encoded
            SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
