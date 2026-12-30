package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.security.SecretVault
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class WireGuardConfBinding(
    val fileName: String,
    val confText: String,
)

@Singleton
class ProfileNetworkBindingStore @Inject constructor(
    private val vault: SecretVault,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun saveConf(accountId: String, fileName: String, confText: String): AppResult<Unit> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        if (confText.isBlank()) return AppResult.Failure(AppError.Validation("WireGuard config cannot be blank"))
        val binding = WireGuardConfBinding(
            fileName = fileName.trim().ifEmpty { "wireguard.conf" },
            confText = confText,
        )
        return vault.put(AccountSecretKeys.confBindingRef(id), json.encodeToString(binding))
    }

    suspend fun loadActiveConf(accountId: String): AppResult<WireGuardConfBinding?> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        return when (val stored = vault.get(AccountSecretKeys.confBindingRef(id))) {
            is AppResult.Failure -> stored
            is AppResult.Success -> {
                val raw = stored.value ?: return AppResult.Success(null)
                runCatching { json.decodeFromString<WireGuardConfBinding>(raw) }.fold(
                    onSuccess = { AppResult.Success(it) },
                    onFailure = { AppResult.Failure(AppError.Security("Stored .conf binding is unreadable")) },
                )
            }
        }
    }

    suspend fun clearConf(accountId: String): AppResult<Unit> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        return vault.remove(AccountSecretKeys.confBindingRef(id))
    }

    suspend fun saveWarpPlusLicense(accountId: String, license: String): AppResult<Unit> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        return when (val normalized = WarpPlusKeyValidator.normalize(license)) {
            is AppResult.Failure -> normalized
            is AppResult.Success -> vault.put(AccountSecretKeys.warpPlusLicenseRef(id), normalized.value)
        }
    }

    suspend fun maskedWarpPlusLicense(accountId: String): AppResult<String?> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        return when (val stored = vault.get(AccountSecretKeys.warpPlusLicenseRef(id))) {
            is AppResult.Failure -> stored
            is AppResult.Success -> AppResult.Success(stored.value?.let(WarpPlusKeyValidator::mask))
        }
    }

    // Logout/relogin must never drop per-account .conf or WARP bindings; session cleanup is auth-only.
    suspend fun onSessionCleared(accountId: String): AppResult<Unit> {
        return when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> AppResult.Success(Unit)
            is AppResult.Failure -> checked
        }
    }
}
