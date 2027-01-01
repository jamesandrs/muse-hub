package com.bidunnn.musehub.core.webviewengine

fun QuotaRefreshResult.inlineSheetStatus(accountName: String): String = when (this) {
    QuotaRefreshResult.Requested -> "Refreshing $accountName quota — see Diagnostics if it fails"
    is QuotaRefreshResult.Skipped -> reason
}
