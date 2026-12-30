package com.bidunnn.musehub.core.security

import com.bidunnn.musehub.core.common.AppResult

interface SecretVault {
    suspend fun put(ref: String, secret: String): AppResult<Unit>
    suspend fun putAll(entries: Map<String, String>): AppResult<Unit>
    suspend fun get(ref: String): AppResult<String?>
    suspend fun getAll(refs: Set<String>): AppResult<Map<String, String>>
    suspend fun remove(ref: String): AppResult<Unit>
    suspend fun contains(ref: String): Boolean
    suspend fun listRefs(): Set<String>
}

internal fun validateSecretRef(ref: String): String? = when {
    ref.isBlank() -> "Secret reference cannot be blank"
    ref.length > 128 -> "Secret reference exceeds 128 characters"
    !ref.matches(Regex("[A-Za-z0-9._:-]+")) -> "Secret reference contains invalid characters"
    else -> null
}
