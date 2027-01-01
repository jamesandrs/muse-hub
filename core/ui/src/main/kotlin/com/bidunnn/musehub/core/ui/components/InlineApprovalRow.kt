package com.bidunnn.musehub.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

sealed interface ApprovalRowAction {
    data class Standard(
        val onAllow: () -> Unit,
        val onAlwaysAllow: () -> Unit,
        val onDeny: () -> Unit,
    ) : ApprovalRowAction

    data class ReviewOnly(
        val openLabel: String,
        val onOpenChat: () -> Unit,
        val onDeny: () -> Unit,
    ) : ApprovalRowAction

    data class HardBlocked(
        val openLabel: String,
        val onOpenChat: () -> Unit,
        val onDeny: () -> Unit,
    ) : ApprovalRowAction
}

@Composable
fun InlineApprovalRow(
    host: String,
    subtitle: String,
    action: ApprovalRowAction,
    modifier: Modifier = Modifier,
    inFlight: Boolean = false,
) {
    val colors = MuseHubTheme.colors
    val isBlocked = action is ApprovalRowAction.HardBlocked
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isBlocked) {
                MuseLockIcon(tint = colors.statusDanger, size = 13.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = host,
                style = MuseHubTextStyles.MonoData,
                color = if (isBlocked) colors.statusDanger else colors.textPrimary,
                maxLines = 1,
            )
        }
        Text(text = subtitle, style = MuseHubTextStyles.Meta, color = if (isBlocked) colors.statusDanger else colors.textSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (action) {
                is ApprovalRowAction.Standard -> {
                    PillButton(if (inFlight) "…" else "Allow", colors.ctaContainer, colors.ctaOnContainer, enabled = !inFlight, onClick = action.onAllow)
                    PillButton("Always", colors.bgWell, colors.textPrimary, enabled = !inFlight, onClick = action.onAlwaysAllow)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "Deny",
                        style = MuseHubTextStyles.Control,
                        color = colors.statusDanger,
                        modifier = Modifier.clickable(enabled = !inFlight, onClick = action.onDeny).padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
                is ApprovalRowAction.ReviewOnly -> {
                    PillButton(action.openLabel, colors.bgWell, colors.textPrimary, enabled = !inFlight, onClick = action.onOpenChat)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "Deny",
                        style = MuseHubTextStyles.Control,
                        color = colors.statusDanger,
                        modifier = Modifier.clickable(enabled = !inFlight, onClick = action.onDeny).padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
                is ApprovalRowAction.HardBlocked -> {
                    PillButton(action.openLabel, colors.bgWell, colors.textPrimary, enabled = !inFlight, onClick = action.onOpenChat)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "Deny",
                        style = MuseHubTextStyles.Control,
                        color = colors.statusDanger,
                        modifier = Modifier.clickable(enabled = !inFlight, onClick = action.onDeny).padding(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PillButton(label: String, bg: Color, fg: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = label, style = MuseHubTextStyles.Control, color = fg, maxLines = 1)
    }
}
