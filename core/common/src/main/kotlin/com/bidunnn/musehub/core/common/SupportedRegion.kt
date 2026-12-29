package com.bidunnn.musehub.core.common

import kotlinx.serialization.Serializable

@Serializable
data class SupportedRegion(
    val id: String,
    val countryCode: String,
    val countryName: String,
    val cityName: String,
    val ianaTimezone: String,
    val acceptLanguage: String,
    val languages: List<String>,
    val latitude: Double,
    val longitude: Double,
    val isCustom: Boolean = false,
)

@Serializable
data class RegionCatalog(
    val version: Int,
    val updatedAt: String,
    val regions: List<SupportedRegion>,
)
