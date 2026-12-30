package com.bidunnn.musehub.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
class KeystoreSecretVault @Inject constructor(
    @ApplicationContext private val context: Context,
) : SecretVault {
    private val mutex = Mutex()
    private val json = Json { encodeDefaults = true }
    private val vaultFile: File get() = File(context.noBackupFilesDir, VAULT_FILENAME)
    private var cache: MutableMap<String, String>? = null

    override suspend fun put(ref: String, secret: String): AppResult<Unit> = mutex.withLock {
        validateSecretRef(ref)?.let { return AppResult.Failure(AppError.Validation(it)) }
        withContext(Dispatchers.IO) {
            val map = when (val loaded = loadMapLocked()) {
                is AppResult.Success -> loaded.value
                is AppResult.Failure -> return@withContext loaded
            }
            val next = map.toMutableMap().apply { put(ref, secret) }
            persistLocked(next).also { result ->
                if (result is AppResult.Success) cache = next
            }
        }
    }

    override suspend fun putAll(entries: Map<String, String>): AppResult<Unit> = mutex.withLock {
        for (ref in entries.keys) {
            validateSecretRef(ref)?.let { return AppResult.Failure(AppError.Validation(it)) }
        }
        if (entries.isEmpty()) return@withLock AppResult.Success(Unit)
        withContext(Dispatchers.IO) {
            val map = when (val loaded = loadMapLocked()) {
                is AppResult.Success -> loaded.value
                is AppResult.Failure -> return@withContext loaded
            }
            val next = map.toMutableMap().apply { putAll(entries) }
            persistLocked(next).also { result ->
                if (result is AppResult.Success) cache = next
            }
        }
    }

    override suspend fun get(ref: String): AppResult<String?> = mutex.withLock {
        validateSecretRef(ref)?.let { return AppResult.Failure(AppError.Validation(it)) }
        withContext(Dispatchers.IO) {
            when (val loaded = loadMapLocked()) {
                is AppResult.Success -> AppResult.Success(loaded.value[ref])
                is AppResult.Failure -> loaded
            }
        }
    }

    override suspend fun getAll(refs: Set<String>): AppResult<Map<String, String>> = mutex.withLock {
        for (ref in refs) {
            validateSecretRef(ref)?.let { return AppResult.Failure(AppError.Validation(it)) }
        }
        if (refs.isEmpty()) return@withLock AppResult.Success(emptyMap())
        withContext(Dispatchers.IO) {
            when (val loaded = loadMapLocked()) {
                is AppResult.Success -> {
                    val out = linkedMapOf<String, String>()
                    for (ref in refs) loaded.value[ref]?.let { out[ref] = it }
                    AppResult.Success(out)
                }
                is AppResult.Failure -> loaded
            }
        }
    }

    override suspend fun remove(ref: String): AppResult<Unit> = mutex.withLock {
        validateSecretRef(ref)?.let { return AppResult.Failure(AppError.Validation(it)) }
        withContext(Dispatchers.IO) {
            val map = when (val loaded = loadMapLocked()) {
                is AppResult.Success -> loaded.value
                is AppResult.Failure -> return@withContext loaded
            }
            if (!map.containsKey(ref)) return@withContext AppResult.Success(Unit)
            val next = map.toMutableMap().apply { remove(ref) }
            persistLocked(next).also { result ->
                if (result is AppResult.Success) cache = next
            }
        }
    }

    override suspend fun contains(ref: String): Boolean = when (val res = get(ref)) {
        is AppResult.Success -> res.value != null
        is AppResult.Failure -> false
    }

    override suspend fun listRefs(): Set<String> = mutex.withLock {
        withContext(Dispatchers.IO) {
            when (val loaded = loadMapLocked()) {
                is AppResult.Success -> loaded.value.keys.toSet()
                is AppResult.Failure -> emptySet()
            }
        }
    }

    private fun loadMapLocked(): AppResult<MutableMap<String, String>> {
        cache?.let { return AppResult.Success(it) }
        val file = vaultFile
        if (!file.exists()) {
            return AppResult.Success(linkedMapOf<String, String>().also { cache = it })
        }
        return try {
            val key = getOrCreateMasterKey()
            val decrypted = when (val res = AesGcmVaultCodec.decrypt(key, file.readBytes())) {
                is AppResult.Success -> res.value
                is AppResult.Failure -> return res
            }
            val decoded = json.decodeFromString<Map<String, String>>(decrypted.toString(Charsets.UTF_8))
            val mutable = decoded.toMutableMap()
            cache = mutable
            AppResult.Success(mutable)
        } catch (e: IOException) {
            AppResult.Failure(AppError.Io("Unable to read vault file", e))
        } catch (_: Exception) {
            AppResult.Failure(AppError.Security("Unable to decode vault contents"))
        }
    }

    private fun persistLocked(map: Map<String, String>): AppResult<Unit> {
        val dir = context.noBackupFilesDir
        if (!dir.exists() && !dir.mkdirs()) {
            return AppResult.Failure(AppError.Io("Unable to create no-backup directory"))
        }
        val tmp = File(dir, "$VAULT_FILENAME.tmp")
        val target = vaultFile
        return try {
            val key = getOrCreateMasterKey()
            val encoded = json.encodeToString(map).toByteArray(Charsets.UTF_8)
            val blob = AesGcmVaultCodec.encrypt(key, encoded)
            FileOutputStream(tmp).use { out ->
                out.write(blob)
                out.fd.sync()
            }
            if (target.exists() && !tmp.renameTo(target)) {
                target.delete()
                check(tmp.renameTo(target)) { "Atomic rename failed" }
            } else if (!target.exists()) {
                check(tmp.renameTo(target)) { "Atomic rename failed" }
            }
            AppResult.Success(Unit)
        } catch (e: Exception) {
            tmp.delete()
            AppResult.Failure(AppError.Io("Unable to persist vault", e))
        }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "musehub_master_vault_v1"
        const val VAULT_FILENAME = "secret_vault.bin"
    }
}
