package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.security.SecretVault
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
class WarpIdentityManager @Inject constructor(
    private val secretVault: SecretVault,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun refFor(accountId: String): String = "warp_id_$accountId"

    suspend fun saveIdentity(accountId: String, record: WarpIdentityRecord): AppResult<Unit> =
        secretVault.put(refFor(accountId), json.encodeToString(record))

    suspend fun loadIdentity(accountId: String): WarpIdentityRecord? {
        val raw = (secretVault.get(refFor(accountId)) as? AppResult.Success)?.value ?: return null
        return runCatching { json.decodeFromString<WarpIdentityRecord>(raw) }.getOrNull()
    }

    suspend fun resetIdentity(accountId: String): AppResult<Unit> =
        secretVault.remove(refFor(accountId))
}
