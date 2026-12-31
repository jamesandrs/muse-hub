package com.bidunnn.musehub.core.common.quota

interface QuotaUsageExtractor {
    fun extract(payload: QuotaRawPayload): ParsedQuotaReading?
}
