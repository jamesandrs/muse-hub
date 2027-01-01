package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalRuleValidator

object HardSafetyGuard {
    private val paymentHosts = setOf(
        "stripe.com", "checkout.stripe.com", "link.com", "paypal.com",
        "checkout.shopify.com", "pay.google.com", "billing.google.com",
    )
    private val paymentKeywords = Regex("""(?i)\b(checkout|purchase|payment|pay now|place order|buy now|subscribe|billing|credit card|debit card|cvv|link by stripe|wire transfer)\b""")
    private val pricePattern = Regex("""[$€£¥]\s?\d+(?:[.,]\d{2})?""")
    private val deleteKeywords = Regex("""(?i)\b(permanently delete|permanent delete|delete account|delete repository|destroy|wipe all|irreversible|cannot be undone|drop database|delete s3 bucket)\b""")

    fun blockReason(request: ApprovalRequest): String? {
        if (ApprovalRuleValidator.isHardBlocked(request.category)) {
            return "Hard Safety Guard: ${request.category} requires manual review"
        }
        if (request.isCheckoutOrPurchase) {
            return "Hard Safety Guard: checkout or purchase detected"
        }
        if (request.isPermanentDelete) {
            return "Hard Safety Guard: permanent deletion detected"
        }
        val host = request.targetHost.trim().lowercase()
        if (paymentHosts.any { host == it || host.endsWith(".$it") }) {
            return "Hard Safety Guard: payment host $host requires manual review"
        }
        val text = listOf(request.summary, request.toolAction).filter { it.isNotBlank() }.joinToString(" ")
        if (paymentKeywords.containsMatchIn(text) || pricePattern.containsMatchIn(text)) {
            return "Hard Safety Guard: payment or billing action requires manual review"
        }
        if (deleteKeywords.containsMatchIn(text)) {
            return "Hard Safety Guard: permanent delete action requires manual review"
        }
        return null
    }
}
