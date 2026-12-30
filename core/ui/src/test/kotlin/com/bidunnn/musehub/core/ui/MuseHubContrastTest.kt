package com.bidunnn.musehub.core.ui

import androidx.compose.ui.graphics.Color
import com.bidunnn.musehub.core.ui.theme.DarkMuseHubColors
import com.bidunnn.musehub.core.ui.theme.LightMuseHubColors
import com.bidunnn.musehub.core.ui.theme.MuseHubColors
import com.bidunnn.musehub.core.ui.theme.OledMuseHubColors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

class MuseHubContrastTest {

    private fun luminance(c: Color): Double {
        fun ch(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
    }

    private fun contrast(fg: Color, bg: Color): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun verifyPalette(name: String, p: MuseHubColors) {
        listOf(
            "primary/canvas" to (p.textPrimary to p.bgCanvas),
            "primary/surface" to (p.textPrimary to p.bgSurface),
            "primary/well" to (p.textPrimary to p.bgWell),
            "secondary/surface" to (p.textSecondary to p.bgSurface),
            "tertiary/canvas" to (p.textTertiary to p.bgCanvas),
            "tertiary/surface" to (p.textTertiary to p.bgSurface),
            "cta" to (p.ctaOnContainer to p.ctaContainer),
            "ok/surface" to (p.statusOk to p.bgSurface),
            "ok/container" to (p.statusOk to p.statusOkContainer),
            "review/surface" to (p.statusReview to p.bgSurface),
            "review/container" to (p.statusReview to p.statusReviewContainer),
            "danger/surface" to (p.statusDanger to p.bgSurface),
            "danger/container" to (p.statusDanger to p.statusDangerContainer),
        ).forEach { (label, pair) ->
            val ratio = contrast(pair.first, pair.second)
            assertTrue("$name $label contrast $ratio < 4.5", ratio >= 4.5)
        }
    }

    @Test fun lightPaletteMeetsWcagAa() = verifyPalette("Light", LightMuseHubColors)
    @Test fun darkPaletteMeetsWcagAa() = verifyPalette("Dark", DarkMuseHubColors)
    @Test fun oledPaletteMeetsWcagAa() = verifyPalette("OLED", OledMuseHubColors)
}
