package com.bidunnn.musehub.core.automation

import com.bidunnn.musehub.core.database.ApprovalCategory

object ApprovalTargetExtractor {
    private val PAY_RE = Regex("""(?i)(stripe|checkout|purchase|payment|billing|credit card|pay now|[$€£¥]\s?\d)""")
    private val IRREVERSIBLE_RE = Regex(
        """(?i)\b(permanently delete|permanent delete|delete account|delete repository|delete s3 bucket|drop database|wipe all|irreversible|cannot be undone|destroy)\b""",
    )
    private val HOST_RE = Regex("""\b([a-z0-9-]+\.)+[a-z]{2,}\b""")
    private val UPLOAD_RE = Regex("""(?i)\b(upload|unggah)\b""")
    private val BROWSE_RE = Regex("""(?i)\b(browse|visit|open)\b""")
    private val FILE_EXT_TLDS = setOf(
        "md", "txt", "json", "js", "ts", "py", "html", "css", "png", "jpg", "jpeg",
        "pdf", "zip", "yml", "yaml", "toml", "sh", "rs", "kt",
    )
    private val KNOWN_HOSTS = listOf(
        "github.com", "muse.ai", "docs.google.com", "drive.google.com", "mail.google.com",
        "gmail.com", "slack.com", "notion.so", "notion.com", "stripe.com", "paypal.com",
    )
    private const val CONTENT_LABEL = "content"

    fun extract(fields: Map<String, String>, title: String, fallbackSummary: String): ApprovalTarget {
        val lookup = HashMap<String, String>()
        fields.forEach { (key, value) ->
            val label = key.trim().lowercase()
            if (label == CONTENT_LABEL) return@forEach
            lookup[label] = value.trim()
        }
        lookup.remove(CONTENT_LABEL)

        val fallbackLine = fallbackSummary.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: ""
        val toolAction = (lookup["action"]?.takeIf { it.isNotEmpty() } ?: title.trim().ifEmpty { fallbackLine })
            .trim()
            .take(160)

        val owner = lookup["repository owner"]?.takeIf { it.isNotEmpty() }
        val repoRaw = lookup["repository"]?.takeIf { it.isNotEmpty() }
        val repository = when {
            owner != null && repoRaw != null -> if (repoRaw.startsWith("$owner/")) repoRaw else "$owner/$repoRaw"
            repoRaw != null -> repoRaw
            else -> null
        }?.take(160)

        val branchRef = lookup["branch or ref"]?.takeIf { it.isNotEmpty() }?.take(160)
        val targetPath = AuditSanitizer.sanitizePath(lookup["file path"])

        val hostText = listOf(toolAction, title, fallbackSummary).joinToString(" ")
        val targetHost = when {
            repository != null || hostText.contains("github", ignoreCase = true) -> "github.com"
            else -> findHost(hostText) ?: "muse.ai"
        }

        val isPermanentDelete = IRREVERSIBLE_RE.containsMatchIn(toolAction)
        val isCheckoutOrPurchase = PAY_RE.containsMatchIn(toolAction)
        val category = when {
            isPermanentDelete -> ApprovalCategory.PERMANENT_DELETE
            isCheckoutOrPurchase -> ApprovalCategory.CHECKOUT
            ApprovalTextRules.isConnectorRead(toolAction) -> ApprovalCategory.CONNECTOR_READ
            UPLOAD_RE.containsMatchIn(toolAction) -> ApprovalCategory.UPLOAD
            BROWSE_RE.containsMatchIn(toolAction) -> ApprovalCategory.BROWSE
            else -> ApprovalCategory.ACTION
        }

        val summary = listOfNotNull(
            toolAction.takeIf { it.isNotBlank() },
            repository,
            branchRef,
            targetPath,
        ).joinToString(" · ").take(240)

        return ApprovalTarget(
            toolAction = toolAction,
            targetHost = targetHost,
            repository = repository,
            branchRef = branchRef,
            targetPath = targetPath,
            category = category,
            isCheckoutOrPurchase = isCheckoutOrPurchase,
            isPermanentDelete = isPermanentDelete,
            summary = summary,
        )
    }

    private fun findHost(text: String): String? {
        KNOWN_HOSTS.firstOrNull { text.contains(it, ignoreCase = true) }?.let { return it }
        HOST_RE.findAll(text).forEach { match ->
            val host = match.value.lowercase()
            val tld = host.substringAfterLast('.')
            if (tld !in FILE_EXT_TLDS) return host
        }
        return null
    }
}
