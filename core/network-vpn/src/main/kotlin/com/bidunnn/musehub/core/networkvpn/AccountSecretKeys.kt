package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult

object AccountSecretKeys {
    private val accountIdRegex = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")

    fun requireAccountUuid(raw: String): AppResult<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return AppResult.Failure(AppError.Validation("Account id cannot be blank"))
        if (!accountIdRegex.matches(trimmed)) {
            return AppResult.Failure(AppError.Validation("Account id must be a stable UUID or profile key"))
        }
        return AppResult.Success(trimmed)
    }

    fun confBindingRef(accountId: String): String = "wg_conf_${validated(accountId)}"
    fun warpIdentityRef(accountId: String): String = "warp_id_${validated(accountId)}"
    fun warpRegistrationRef(accountId: String): String = "warp_reg_${validated(accountId)}"
    fun warpPlusLicenseRef(accountId: String): String = "warp_plus_${validated(accountId)}"
    fun proxyCredentialRef(accountId: String): String = "proxy_${validated(accountId)}"

    private fun validated(accountId: String): String = when (val result = requireAccountUuid(accountId)) {
        is AppResult.Success -> result.value
        is AppResult.Failure -> throw IllegalArgumentException(result.error.message)
    }
}
