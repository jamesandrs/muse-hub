package com.bidunnn.musehub.core.networkvpn

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult
import kotlinx.serialization.Serializable

@Serializable
data class WarpIdentityRecord(
    val deviceTag: String,
    val privateKey: String,
    val endpoint: String,
    val warpPlusLicenseMasked: String? = null,
    val createdAtMs: Long = 0L,
)

data class WarpEndpointProbe(
    val host: String,
    val port: Int,
    val rttMs: Int,
    val countryCode: String,
)

object WarpPlusKeyValidator {
    private val keyRegex = Regex("""^[A-Za-z0-9]{8}-[A-Za-z0-9]{8}-[A-Za-z0-9]{8}$""")

    fun normalize(raw: String): AppResult<String> {
        val trimmed = raw.trim()
        return if (keyRegex.matches(trimmed)) {
            AppResult.Success(trimmed)
        } else {
            AppResult.Failure(AppError.Validation("WARP+ license must match XXXXXXXX-XXXXXXXX-XXXXXXXX"))
        }
    }

    fun mask(raw: String): String {
        val clean = raw.trim()
        val tail = if (clean.length >= 4) clean.takeLast(4) else "****"
        return "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022-\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022-$tail"
    }
}
