package com.bidunnn.musehub.feature.more

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.ui.components.MuseSwitch
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import com.bidunnn.musehub.core.ui.theme.ThemeMode

@Composable
fun MoreScreen(
    themeMode: ThemeMode,
    flagSecureEnabled: Boolean,
    isolationStatusLabel: String,
    isolationPassed: Boolean?,
    onThemeChange: (ThemeMode) -> Unit,
    onFlagSecureChange: (Boolean) -> Unit,
    onRunIsolationSelfTest: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    Column(
        modifier = Modifier.fillMaxSize().background(colors.bgCanvas).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("More", style = MuseHubTextStyles.ScreenTitle, color = colors.textPrimary)
        Text("Appearance", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(
                ThemeMode.SYSTEM to "System",
                ThemeMode.LIGHT to "Light",
                ThemeMode.DARK to "Dark",
                ThemeMode.OLED to "OLED",
            ).forEach { (mode, label) ->
                val selected = themeMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) colors.ctaContainer else colors.bgSurface)
                        .clickable { onThemeChange(mode) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MuseHubTextStyles.Control, color = if (selected) colors.ctaOnContainer else colors.textSecondary)
                }
            }
        }
        Text("Privacy & diagnostics", style = MuseHubTextStyles.SectionHeader, color = colors.textPrimary)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.bgSurface)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(18.dp)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Screen privacy (FLAG_SECURE)", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    Text("Block screenshots and app-switcher preview", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                }
                MuseSwitch(checked = flagSecureEnabled, onCheckedChange = onFlagSecureChange)
            }
            HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onRunIsolationSelfTest).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Isolation self-test", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                    Text("Verify distinct ProfileStore jars with zero leakage", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
                }
                val statusColor = when (isolationPassed) {
                    true -> colors.statusOk
                    false -> colors.statusDanger
                    null -> colors.textSecondary
                }
                Text(isolationStatusLabel, style = MuseHubTextStyles.Control, color = statusColor)
            }
            HorizontalDivider(color = colors.borderSubtle, thickness = 1.dp)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("Backup (.mhbak AES-256) & Vault", style = MuseHubTextStyles.RowTitle, color = colors.textPrimary)
                Text("Arrives in Milestone 5. Session cookie export stays OFF by default.", style = MuseHubTextStyles.Meta, color = colors.textTertiary)
            }
        }
    }
}
