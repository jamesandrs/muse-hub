package com.bidunnn.musehub.core.common

import java.time.ZoneId
import kotlinx.serialization.json.Json

class SupportedRegionRegistry(
    private val version: Int,
    private val updatedAt: String,
    regions: List<SupportedRegion>,
) {
    private val byId: Map<String, SupportedRegion> = regions.associateBy { it.id }
    private val validZoneIds: Set<String> = ZoneId.getAvailableZoneIds()

    fun catalogVersion(): Int = version
    fun catalogUpdatedAt(): String = updatedAt
    fun allRegions(): List<SupportedRegion> = byId.values.toList()
    fun findById(id: String): SupportedRegion? = byId[id]
    fun findByCountryCode(code: String): List<SupportedRegion> {
        val normalized = code.trim().uppercase()
        return byId.values.filter { it.countryCode == normalized }
    }
    fun isSupportedCountry(code: String): Boolean = findByCountryCode(code).isNotEmpty()

    fun upsertCustom(region: SupportedRegion): AppResult<SupportedRegionRegistry> {
        val normalized = region.copy(countryCode = region.countryCode.trim().uppercase(), isCustom = true)
        val error = validate(normalized)
        if (error != null) return AppResult.Failure(AppError.Validation(error))
        val updated = byId.toMutableMap().apply { put(normalized.id, normalized) }
        return AppResult.Success(SupportedRegionRegistry(version, updatedAt, updated.values.toList()))
    }

    fun removeCustom(id: String): SupportedRegionRegistry {
        val existing = byId[id] ?: return this
        if (!existing.isCustom) return this
        return SupportedRegionRegistry(version, updatedAt, byId.values.filterNot { it.id == id })
    }

    fun mergeCatalog(remote: RegionCatalog): SupportedRegionRegistry {
        val custom = byId.values.filter { it.isCustom }
        val merged = linkedMapOf<String, SupportedRegion>()
        remote.regions.forEach { merged[it.id] = it.copy(isCustom = false) }
        custom.forEach { merged[it.id] = it }
        return SupportedRegionRegistry(remote.version, remote.updatedAt, merged.values.toList())
    }

    private fun validate(r: SupportedRegion): String? = when {
        r.id.isBlank() -> "Region id cannot be blank"
        !r.countryCode.matches(Regex("[A-Z]{2}")) -> "Country code must be 2 uppercase ISO letters"
        r.cityName.isBlank() || r.countryName.isBlank() -> "Country and city names cannot be blank"
        r.ianaTimezone !in validZoneIds -> "Unknown IANA timezone: ${r.ianaTimezone}"
        r.latitude !in -90.0..90.0 -> "Latitude out of range"
        r.longitude !in -180.0..180.0 -> "Longitude out of range"
        r.languages.isEmpty() -> "At least one language tag is required"
        else -> null
    }

    companion object {
        private const val BUNDLED_PATH = "/muse_regions_v1.json"
        private val json = Json { ignoreUnknownKeys = true }

        fun loadBundled(): SupportedRegionRegistry {
            val stream = SupportedRegionRegistry::class.java.getResourceAsStream(BUNDLED_PATH)
                ?: error("Missing bundled region catalog: $BUNDLED_PATH")
            val text = stream.bufferedReader().use { it.readText() }
            val catalog = json.decodeFromString<RegionCatalog>(text)
            return SupportedRegionRegistry(catalog.version, catalog.updatedAt, catalog.regions)
        }
    }
}
