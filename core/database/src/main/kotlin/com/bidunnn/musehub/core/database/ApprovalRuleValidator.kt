package com.bidunnn.musehub.core.database

import com.bidunnn.musehub.core.common.AppError
import com.bidunnn.musehub.core.common.AppResult

object ApprovalRuleValidator {
    val HARD_BLOCKED_CATEGORIES: Set<ApprovalCategory> = setOf(
        ApprovalCategory.CHECKOUT,
        ApprovalCategory.PURCHASE,
        ApprovalCategory.PAYMENT,
        ApprovalCategory.BILLING,
        ApprovalCategory.PERMANENT_DELETE,
    )

    private val hostRegex = Regex("""^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$""")

    fun isHardBlocked(category: ApprovalCategory): Boolean = category in HARD_BLOCKED_CATEGORIES

    fun normalizeAndValidate(
        category: ApprovalCategory,
        rawHost: String,
    ): AppResult<String> {
        if (isHardBlocked(category)) {
            return AppResult.Failure(
                AppError.Security("Category $category can never have an auto-approve rule"),
            )
        }
        val host = rawHost.trim().lowercase()
        if (host.isEmpty()) {
            return AppResult.Failure(AppError.Validation("Host pattern cannot be blank"))
        }
        if (host == "*" || host.contains("*") || host.contains("/") || host.contains("://") || host.contains("@")) {
            return AppResult.Failure(AppError.Validation("Use a bare domain name without wildcards or schemes"))
        }
        if (!hostRegex.matches(host)) {
            return AppResult.Failure(AppError.Validation("Invalid host domain: $host"))
        }
        return AppResult.Success(host)
    }
}
