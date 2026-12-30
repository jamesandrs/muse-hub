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

    suspend fun saveIdentity(accountId: String, record: WarpIdentityRecord): AppResult<Unit> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        return secretVault.put(AccountSecretKeys.warpIdentityRef(id), json.encodeToString(record))
    }

    suspend fun loadIdentity(accountId: String): WarpIdentityRecord? {
        val id = (AccountSecretKeys.requireAccountUuid(accountId) as? AppResult.Success)?.value ?: return null
        val raw = (secretVault.get(AccountSecretKeys.warpIdentityRef(id)) as? AppResult.Success)?.value ?: return null
        return runCatching { json.decodeFromString<WarpIdentityRecord>(raw) }.getOrNull()
    }

    suspend fun saveRegistration(accountId: String, registration: WarpRegistration): AppResult<Unit> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        return secretVault.put(AccountSecretKeys.warpRegistrationRef(id), json.encodeToString(registration))
    }

    suspend fun loadRegistration(accountId: String): WarpRegistration? {
        val id = (AccountSecretKeys.requireAccountUuid(accountId) as? AppResult.Success)?.value ?: return null
        val raw = (secretVault.get(AccountSecretKeys.warpRegistrationRef(id)) as? AppResult.Success)?.value ?: return null
        return runCatching { json.decodeFromString<WarpRegistration>(raw) }.getOrNull()
    }

    suspend fun resetIdentity(accountId: String): AppResult<Unit> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        val identityRemoved = secretVault.remove(AccountSecretKeys.warpIdentityRef(id))
        if (identityRemoved is AppResult.Failure) return identityRemoved
        return secretVault.remove(AccountSecretKeys.warpRegistrationRef(id))
    }
}
