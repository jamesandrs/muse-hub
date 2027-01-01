package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import com.bidunnn.musehub.core.security.SecretVault
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class WireGuardConfBinding(
    val fileName: String,
    val confText: String,
    val configId: String = "",
)

object TunnelConfigIdentity {
    fun fingerprint(confText: String): String {
        val normalized = confText.replace("\r\n", "\n").replace("\r", "\n")
        val lines = normalized.split("\n").map { it.trimEnd(' ') }
        var end = lines.size
        while (end > 0 && lines[end - 1].isBlank()) end--
        val cleaned = lines.subList(0, end).joinToString("\n")
        val digest = MessageDigest.getInstance("SHA-256").digest(cleaned.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun newConfigId(): String = "cfg_" + UUID.randomUUID().toString()
}

@Singleton
class ProfileNetworkBindingStore @Inject constructor(
    private val vault: SecretVault,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun saveConf(accountId: String, fileName: String, confText: String, configId: String? = null): AppResult<Unit> {
        val id = when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
            is AppResult.Success -> checked.value
            is AppResult.Failure -> return checked
        }
        if (confText.isBlank()) return AppResult.Failure(AppError.Validation("WireGuard config cannot be blank"))
        val resolvedConfigId = configId ?: resolveSharedConfigId(accountId, confText)
        val binding = WireGuardConfBinding(
            fileName = fileName.trim().ifEmpty { "wireguard.conf" },
            confText = confText,
            configId = resolvedConfigId,
        )
        return vault.put(AccountSecretKeys.confBindingRef(id), json.encodeToString(binding))
    }

    private suspend fun effectiveConfigId(binding: WireGuardConfBinding): String =
        binding.configId.takeIf { it.isNotBlank() } ?: ("legacy_" + TunnelConfigIdentity.fingerprint(binding.confText))

    private suspend fun resolveSharedConfigId(accountId: String, confText: String): String {
        val existing = loadActiveConf(accountId)
        val currentBinding = if (existing is AppResult.Success) existing.value else null
        if (currentBinding != null && currentBinding.configId.isNotBlank()) {
            return currentBinding.configId
        }
        val fingerprint = TunnelConfigIdentity.fingerprint(confText)
        val refs = runCatching { vault.listRefs() }.getOrDefault(emptySet())
            .filter { it.startsWith("wg_conf_") }.toSet()
        if (refs.isNotEmpty()) {
            val loaded = vault.getAll(refs)
            if (loaded is AppResult.Success) {
                for (entry in loaded.value) {
                    val decoded = runCatching { json.decodeFromString<WireGuardConfBinding>(entry.value ?: continue) }.getOrNull()
                        ?: continue
                    if (effectiveConfigId(decoded).removePrefix("legacy_") == fingerprint ||
                        TunnelConfigIdentity.fingerprint(decoded.confText) == fingerprint
                    ) {
                        return effectiveConfigId(decoded)
                    }
                }
            }
        }
        return TunnelConfigIdentity.newConfigId()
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
                    onSuccess = { binding ->
                        val filled = if (binding.configId.isBlank()) {
                            binding.copy(configId = "legacy_" + TunnelConfigIdentity.fingerprint(binding.confText))
                        } else binding
                        AppResult.Success(filled)
                    },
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

    suspend fun loadAllConfBindings(accountIds: Collection<String>): Map<String, WireGuardConfBinding> {
        val refsByAccount = accountIds.mapNotNull { accountId ->
            when (val checked = AccountSecretKeys.requireAccountUuid(accountId)) {
                is AppResult.Success -> accountId to AccountSecretKeys.confBindingRef(checked.value)
                is AppResult.Failure -> null
            }
        }.toMap()
        if (refsByAccount.isEmpty()) return emptyMap()
        val loaded = vault.getAll(refsByAccount.values.toSet())
        val values = if (loaded is AppResult.Success) loaded.value else emptyMap()
        val out = mutableMapOf<String, WireGuardConfBinding>()
        refsByAccount.forEach { (accountId, ref) ->
            val raw = values[ref] ?: return@forEach
            val binding = runCatching { json.decodeFromString<WireGuardConfBinding>(raw) }.getOrNull() ?: return@forEach
            val filled = if (binding.configId.isBlank()) {
                binding.copy(configId = "legacy_" + TunnelConfigIdentity.fingerprint(binding.confText))
            } else binding
            out[accountId] = filled
        }
        return out
    }

    suspend fun cloneConfToSeparateConfig(accountId: String): AppResult<WireGuardConfBinding?> {
        val loaded = loadActiveConf(accountId)
        val binding = if (loaded is AppResult.Success) loaded.value else return AppResult.Failure(AppError.Security("Stored .conf binding is unreadable"))
        if (binding == null) return AppResult.Success(null)
        val newId = TunnelConfigIdentity.newConfigId()
        val saved = saveConf(accountId, binding.fileName, binding.confText, configId = newId)
        if (saved is AppResult.Failure) return saved
        return AppResult.Success(binding.copy(configId = newId))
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
