package com.bidunnn.musehub.feature.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@Composable
fun VaultPlaceholderScreen() {
    val colors = MuseHubTheme.colors
    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Vault & skills", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Skills (.md/.txt/.json), Prompts, Broadcast, and Task Board activate in Milestone 5.", style = MuseHubTextStyles.Body, color = colors.textSecondary)
        }
    }
}
