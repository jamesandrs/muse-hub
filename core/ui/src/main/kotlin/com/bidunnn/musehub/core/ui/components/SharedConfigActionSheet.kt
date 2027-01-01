package com.bidunnn.musehub.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedConfigActionSheet(
    title: String,
    affectedNames: String,
    actingName: String,
    onApplyToAll: () -> Unit,
    onCloneSeparate: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = MuseHubTheme.colors
    ModalBottomSheet(
        onDismissRequest = onCancel,
        containerColor = colors.bgSurface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MuseHubTextStyles.SubTitle, color = colors.textPrimary)
            Text(
                "Profiles share this VPN config: $affectedNames.",
                style = MuseHubTextStyles.Body,
                color = colors.textSecondary,
            )
            SharedActionRow(
                title = "Apply to all",
                subtitle = "Affects $affectedNames",
                primary = true,
                onClick = onApplyToAll,
            )
            SharedActionRow(
                title = "Clone / assign separate config",
                subtitle = "Only $actingName changes; others keep current",
                primary = false,
                onClick = onCloneSeparate,
            )
            TextButton(onClick = onCancel) { Text("Cancel", color = colors.textSecondary) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SharedActionRow(title: String, subtitle: String, primary: Boolean, onClick: () -> Unit) {
    val colors = MuseHubTheme.colors
    val bg = if (primary) colors.ctaContainer else colors.bgWell
    val fg = if (primary) colors.ctaOnContainer else colors.textPrimary
    val sub = if (primary) colors.ctaOnContainer else colors.textSecondary
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$title, $subtitle" }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MuseHubTextStyles.RowTitle, color = fg)
            Text(subtitle, style = MuseHubTextStyles.Meta, color = sub)
        }
    }
}
