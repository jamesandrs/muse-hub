package com.bidunnn.musehub.core.common.quota

interface QuotaUsageExtractor {
    fun extract(payload: QuotaRawPayload): ParsedQuotaReading?

    fun extractWithDiagnostic(payload: QuotaRawPayload): QuotaParseResult {
        val reading = extract(payload)
        return QuotaParseResult(
            reading = reading,
            reason = if (reading == null) "parse_empty" else null,
        )
    }
}
