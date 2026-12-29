package com.bidunnn.musehub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@Composable
fun UnsupportedWebViewScreen(
    providerVersion: String?,
    onOpenStore: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Update Android System WebView", style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
            Text(
                text = "Your installed WebView (${providerVersion ?: "unknown"}) does not support MULTI_PROFILE isolation. Muse Hub refuses to share one cookie jar across accounts.",
                style = MuseHubTextStyles.Body,
                color = colors.textSecondary,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.ctaContainer)
                    .clickable(onClick = onOpenStore),
                contentAlignment = Alignment.Center,
            ) {
                Text("Open WebView in Play Store", style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
            }
        }
    }
}
