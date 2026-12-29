package com.bidunnn.musehub.core.backup

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.database.SkillFormat
import com.bidunnn.musehub.core.database.SkillKind
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Decodes ncholis/muse-workspace (MIT license) backup archives:
 * - Android: "MUSE-ANDROID-1" (PBKDF2WithHmacSHA256 600k + AES-256-GCM + AAD + binary stream)
 * - Desktop: "MWB1\n" (Argon2id 64 MiB t=3 p=1 + AES-256-GCM + UTF-8 JSON)
 */
enum class MwbFormat { ANDROID_V1, DESKTOP_MWB1 }

data class MwbAccount(val sourceId: String?, val name: String, val tags: String, val pinned: Boolean)
data class MwbGroup(val name: String, val memberNames: List<String>)
data class MwbEntry(val kind: SkillKind, val name: String, val body: String, val description: String)
data class MwbCookie(val name: String, val value: String, val domain: String, val path: String, val secure: Boolean, val httpOnly: Boolean)

data class MwbArchive(
    val format: MwbFormat,
    val accounts: List<MwbAccount>,
    val groups: List<MwbGroup>,
    val entries: List<MwbEntry>,
    val cookiesByAccountId: Map<String, List<MwbCookie>> = emptyMap(),
)

object MwbImporter {
    internal val ANDROID_HEADER = "MUSE-ANDROID-1".toByteArray(Charsets.US_ASCII)
    internal val DESKTOP_MAGIC = byteArrayOf(0x4D, 0x57, 0x42, 0x31, 0x0A) // MWB1\n
    private const val SALT_LEN = 16
    private const val NONCE_LEN = 12
    private const val TAG_BITS = 128
    private const val TAG_BYTES = 16
    private const val MAX_ARCHIVE_BYTES = 8 * 1024 * 1024
    private const val ANDROID_PBKDF2_ROUNDS = 600_000
    private const val ARGON2_MEM_KB = 64 * 1024
    private const val ARGON2_ITERS = 3
    private const val ARGON2_LANES = 1
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun detectFormat(bytes: ByteArray): MwbFormat? = when {
        bytes.size >= ANDROID_HEADER.size && bytes.copyOfRange(0, ANDROID_HEADER.size).contentEquals(ANDROID_HEADER) -> MwbFormat.ANDROID_V1
        bytes.size >= DESKTOP_MAGIC.size && bytes.copyOfRange(0, DESKTOP_MAGIC.size).contentEquals(DESKTOP_MAGIC) -> MwbFormat.DESKTOP_MWB1
        else -> null
    }

    fun open(bytes: ByteArray, passphrase: CharArray): AppResult<MwbArchive> {
        try {
            if (passphrase.isEmpty()) return AppResult.Failure(AppError.Validation("Passphrase cannot be empty"))
            if (bytes.size > MAX_ARCHIVE_BYTES) return AppResult.Failure(AppError.Validation("Archive exceeds 8 MB safety limit"))
            return when (detectFormat(bytes)) {
                MwbFormat.ANDROID_V1 -> openAndroid(bytes, passphrase)
                MwbFormat.DESKTOP_MWB1 -> openDesktop(bytes, passphrase)
                null -> AppResult.Failure(AppError.Validation("Not a recognized muse-workspace .mwb file"))
            }
        } finally {
            Arrays.fill(passphrase, 0.toChar())
        }
    }

    private fun openAndroid(bytes: ByteArray, passphrase: CharArray): AppResult<MwbArchive> {
        val headerLen = ANDROID_HEADER.size
        if (bytes.size < headerLen + SALT_LEN + NONCE_LEN + TAG_BYTES) {
            return AppResult.Failure(AppError.Security("Corrupt Android .mwb archive"))
        }
        val salt = bytes.copyOfRange(headerLen, headerLen + SALT_LEN)
        val nonce = bytes.copyOfRange(headerLen + SALT_LEN, headerLen + SALT_LEN + NONCE_LEN)
        val ct = bytes.copyOfRange(headerLen + SALT_LEN + NONCE_LEN, bytes.size)
        val keyBytes = derivePbkdf2(passphrase, salt, ANDROID_PBKDF2_ROUNDS)
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(ANDROID_HEADER)
            cipher.doFinal(ct)
        } catch (_: GeneralSecurityException) {
            return AppResult.Failure(AppError.Security("Wrong passphrase or damaged Android .mwb"))
        } finally {
            keyBytes.fill(0)
        }
        return parseAndroidBinary(plain)
    }

    private fun parseAndroidBinary(plain: ByteArray): AppResult<MwbArchive> = try {
        val src = DataInputStream(ByteArrayInputStream(plain))
        fun count(): Int = src.readInt().also { require(it in 0..10_000) }
        fun text(): String {
            val len = src.readInt()
            require(len in 0..src.available())
            return ByteArray(len).also(src::readFully).decodeToString(throwOnInvalidSequence = true)
        }
        fun nonBlank(): String = text().also { require(it.isNotBlank()) }
        val accounts = List(count()) { MwbAccount(sourceId = null, name = nonBlank(), tags = text(), pinned = src.readBoolean()) }
        val groups = List(count()) {
            val title = nonBlank()
            val members = List(count().also { require(it in 2..50) }) { nonBlank() }
            MwbGroup(title, members)
        }
        val entries = List(count()) {
            val isSkill = src.readBoolean()
            MwbEntry(if (isSkill) SkillKind.SKILL else SkillKind.PROMPT, nonBlank(), text(), text())
        }
        require(src.available() == 0)
        AppResult.Success(MwbArchive(MwbFormat.ANDROID_V1, accounts, groups, entries))
    } catch (_: Exception) {
        AppResult.Failure(AppError.Validation("Corrupt Android .mwb payload structure"))
    }

    private fun openDesktop(bytes: ByteArray, passphrase: CharArray): AppResult<MwbArchive> {
        val headerLen = DESKTOP_MAGIC.size
        if (bytes.size < headerLen + SALT_LEN + NONCE_LEN + TAG_BYTES) {
            return AppResult.Failure(AppError.Security("Corrupt desktop .mwb archive"))
        }
        val salt = bytes.copyOfRange(headerLen, headerLen + SALT_LEN)
        val nonce = bytes.copyOfRange(headerLen + SALT_LEN, headerLen + SALT_LEN + NONCE_LEN)
        val ct = bytes.copyOfRange(headerLen + SALT_LEN + NONCE_LEN, bytes.size)
        val passUtf8 = String(passphrase).toByteArray(Charsets.UTF_8)
        val keyBytes = deriveArgon2id(passUtf8, salt)
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.doFinal(ct)
        } catch (_: GeneralSecurityException) {
            return AppResult.Failure(AppError.Security("Wrong passphrase or damaged desktop .mwb"))
        } finally {
            passUtf8.fill(0)
            keyBytes.fill(0)
        }
        return parseDesktopJson(plain.toString(Charsets.UTF_8))
    }

    private fun parseDesktopJson(rawJson: String): AppResult<MwbArchive> = try {
        val root = json.parseToJsonElement(rawJson) as JsonObject
        fun JsonObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull { k -> (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }
        val accounts = (root["accounts"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = o.str("name", "label", "title", "id") ?: return@mapNotNull null
            val tags = o.str("tags") ?: (o["tags"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.joinToString(",") ?: ""
            val pinned = (o["pinned"] as? JsonPrimitive)?.booleanOrNull ?: false
            MwbAccount(o.str("id"), name, tags, pinned)
        }
        val skills = (root["skills"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val title = o.str("name", "title") ?: return@mapNotNull null
            val body = o.str("body", "content", "text") ?: return@mapNotNull null
            MwbEntry(SkillKind.SKILL, title, body, o.str("description", "desc").orEmpty())
        }
        val prompts = (root["prompts"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val title = o.str("name", "title") ?: return@mapNotNull null
            val body = o.str("body", "content", "text", "prompt") ?: return@mapNotNull null
            MwbEntry(SkillKind.PROMPT, title, body, o.str("description", "desc").orEmpty())
        }
        val cookiesMap = linkedMapOf<String, List<MwbCookie>>()
        (root["cookies"] as? JsonObject)?.forEach { (accId, arrEl) ->
            val list = (arrEl as? JsonArray).orEmpty().mapNotNull { cEl ->
                val co = cEl as? JsonObject ?: return@mapNotNull null
                val cname = co.str("name") ?: return@mapNotNull null
                val cval = (co["value"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val cdom = co.str("domain") ?: ".muse.ai"
                val cpath = co.str("path") ?: "/"
                val csec = (co["secure"] as? JsonPrimitive)?.booleanOrNull ?: true
                val cho = (co["http_only"] as? JsonPrimitive)?.booleanOrNull ?: (co["httpOnly"] as? JsonPrimitive)?.booleanOrNull ?: false
                MwbCookie(cname, cval, cdom, cpath, csec, cho)
            }
            if (list.isNotEmpty()) cookiesMap[accId] = list
        }
        AppResult.Success(MwbArchive(MwbFormat.DESKTOP_MWB1, accounts, emptyList(), skills + prompts, cookiesMap))
    } catch (_: Exception) {
        AppResult.Failure(AppError.Validation("Invalid desktop .mwb JSON payload"))
    }

    internal fun derivePbkdf2(password: CharArray, salt: ByteArray, rounds: Int = ANDROID_PBKDF2_ROUNDS): ByteArray {
        val spec = PBEKeySpec(password, salt, rounds, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    internal fun deriveArgon2id(passwordUtf8: ByteArray, salt: ByteArray): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(ARGON2_MEM_KB)
            .withIterations(ARGON2_ITERS)
            .withParallelism(ARGON2_LANES)
            .withSalt(salt)
            .build()
        val gen = Argon2BytesGenerator().apply { init(params) }
        return ByteArray(32).also { out -> gen.generateBytes(passwordUtf8, out, 0, out.size) }
    }
}
