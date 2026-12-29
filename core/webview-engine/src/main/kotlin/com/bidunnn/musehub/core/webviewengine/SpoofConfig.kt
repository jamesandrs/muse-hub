package com.bidunnn.musehub.core.webviewengine

import com.bidunnn.musehub.core.common.SupportedRegion
import kotlinx.serialization.Serializable

@Serializable
enum class DevicePresetKind { ANDROID_FLAGSHIP, DESKTOP_CHROME }

@Serializable
data class SpoofConfig(
    val enabled: Boolean = true,
    val devicePreset: DevicePresetKind = DevicePresetKind.ANDROID_FLAGSHIP,
    val userAgent: String = ANDROID_UA,
    val platform: String = "Linux armv8l",
    val chPlatform: String = "Android",
    val chMobile: Boolean = true,
    val screenWidth: Int = 412,
    val screenHeight: Int = 915,
    val devicePixelRatio: Double = 2.625,
    val hardwareConcurrency: Int = 8,
    val deviceMemoryGb: Int = 8,
    val spoofTimezone: Boolean = true,
    val spoofLanguage: Boolean = true,
    val spoofGeolocation: Boolean = true,
    val webRtcRelayOnly: Boolean = true,
    val canvasNoiseEnabled: Boolean = false,
) {
    companion object {
        const val ANDROID_UA = "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Mobile Safari/537.36"
        const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36"

        fun forRegion(region: SupportedRegion, preset: DevicePresetKind = DevicePresetKind.ANDROID_FLAGSHIP): SpoofConfig =
            when (preset) {
                DevicePresetKind.ANDROID_FLAGSHIP -> SpoofConfig(devicePreset = preset)
                DevicePresetKind.DESKTOP_CHROME -> SpoofConfig(
                    devicePreset = preset,
                    userAgent = DESKTOP_UA,
                    platform = "Linux x86_64",
                    chPlatform = "Linux",
                    chMobile = false,
                    screenWidth = 1440,
                    screenHeight = 900,
                    devicePixelRatio = 2.0,
                    hardwareConcurrency = 8,
                    deviceMemoryGb = 8,
                )
            }
    }
}
