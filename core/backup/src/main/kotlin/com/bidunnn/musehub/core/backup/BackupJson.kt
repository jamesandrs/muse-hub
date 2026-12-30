package com.bidunnn.musehub.core.backup

import kotlinx.serialization.json.Json

internal val BackupJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
    explicitNulls = false
}
