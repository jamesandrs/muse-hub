package com.bidunnn.musehub.core.common

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportedRegionRegistryTest {

    @Test
    fun bundledCatalogHasUniqueIdsAndValidTimezones() {
        val registry = SupportedRegionRegistry.loadBundled()
        val all = registry.allRegions()
        assertTrue("Expected at least 50 presets", all.size >= 50)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        val validZones = ZoneId.getAvailableZoneIds()
        all.forEach { region ->
            assertTrue("Bad country code: ${region.countryCode}", region.countryCode.matches(Regex("[A-Z]{2}")))
            assertTrue("Bad TZ for ${region.id}: ${region.ianaTimezone}", region.ianaTimezone in validZones)
            assertTrue("Bad lat for ${region.id}", region.latitude in -90.0..90.0)
            assertTrue("Bad lng for ${region.id}", region.longitude in -180.0..180.0)
        }
    }

    @Test
    fun coversKeyMarketsAndAll27EuCountries() {
        val registry = SupportedRegionRegistry.loadBundled()
        val eu = listOf(
            "AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU",
            "IE", "IT", "LV", "LT", "LU", "MT", "NL", "PL", "PT", "RO", "SK", "SI", "ES", "SE",
        )
        (eu + listOf("US", "CA", "JP", "SG", "GB", "AU", "BR", "MX", "KR", "TW", "NZ", "HK", "IN", "IL", "CH", "NO", "IS", "LI", "SA", "AE", "QA", "KW", "BH", "OM")).forEach { code ->
            assertTrue("Missing $code", registry.isSupportedCountry(code))
        }
        assertTrue(registry.isSupportedCountry("sg"))
        assertFalse(registry.isSupportedCountry("ID"))
    }

    @Test
    fun customRegionUpsertValidatesAndSurvivesCatalogMerge() {
        val base = SupportedRegionRegistry.loadBundled()
        val custom = SupportedRegion(
            id = "id-jkt-custom",
            countryCode = "ID",
            countryName = "Indonesia",
            cityName = "Jakarta",
            ianaTimezone = "Asia/Jakarta",
            acceptLanguage = "id-ID,en-US;q=0.8",
            languages = listOf("id-ID", "en-US"),
            latitude = -6.2088,
            longitude = 106.8456,
            isCustom = true,
        )
        val updated = (base.upsertCustom(custom) as AppResult.Success).value
        assertTrue(updated.isSupportedCountry("ID"))
        assertNotNull(updated.findById("id-jkt-custom"))

        val merged = updated.mergeCatalog(RegionCatalog(version = 2, updatedAt = "2027-01-01", regions = base.allRegions()))
        assertTrue(merged.isSupportedCountry("ID"))

        val badTz = updated.upsertCustom(custom.copy(id = "bad", ianaTimezone = "Mars/Olympus"))
        assertTrue(badTz is AppResult.Failure)

        val afterDeleteBundled = merged.removeCustom("sg-sin")
        assertTrue("Bundled region must not be deleted", afterDeleteBundled.findById("sg-sin") != null)

        val afterDeleteCustom = merged.removeCustom("id-jkt-custom")
        assertFalse(afterDeleteCustom.isSupportedCountry("ID"))
    }
}
