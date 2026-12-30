package com.bidunnn.musehub.core.ui.feedback

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.bidunnn.musehub.core.ui.theme.MuseHubColors
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme
import kotlinx.coroutines.delay

@Composable
fun ToastHost(manager: ToastManager, modifier: Modifier = Modifier) {
    val toasts by manager.toasts.collectAsState()
    val current = toasts.firstOrNull() ?: return
    val colors = MuseHubTheme.colors

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(100f),
        contentAlignment = Alignment.TopCenter,
    ) {
        ToastCard(manager = manager, message = current, colors = colors)
    }
}

@Composable
private fun ToastCard(
    manager: ToastManager,
    message: ToastMessage,
    colors: MuseHubColors,
) {
    val container: Color
    val border: Color
    val content: Color
    val glyph: String
    when (message.severity) {
        ToastSeverity.SUCCESS -> {
            container = colors.statusOkContainer
            border = colors.statusOk
            content = colors.statusOk
            glyph = "✓"
        }
        ToastSeverity.INFO -> {
            container = colors.bgWell
            border = colors.borderSubtle
            content = colors.textPrimary
            glyph = "i"
        }
        ToastSeverity.WARNING -> {
            container = colors.statusReviewContainer
            border = colors.statusReviewBorder
            content = colors.statusReview
            glyph = "!"
        }
        ToastSeverity.ERROR -> {
            container = colors.statusDangerContainer
            border = colors.statusDanger
            content = colors.statusDanger
            glyph = "×"
        }
    }

    val interactionSource = remember(message.id) { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    var focused by remember(message.id) { mutableStateOf(false) }
    val paused = isHovered || focused

    var remainingMillis by remember(message.id) { mutableLongStateOf(message.durationMillis) }
    LaunchedEffect(message.id, paused) {
        if (message.requiresAcknowledgment) return@LaunchedEffect
        if (paused) return@LaunchedEffect
        val toWait = remainingMillis
        if (toWait <= 0L) {
            manager.dismiss(message.id)
            return@LaunchedEffect
        }
        val startedAt = System.currentTimeMillis()
        try {
            delay(toWait)
            manager.dismiss(message.id)
        } finally {
            val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            remainingMillis = (remainingMillis - elapsed).coerceAtLeast(0L)
        }
    }

    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(container)
            .border(1.dp, border, shape)
            .hoverable(interactionSource)
            .onFocusChanged { focusState -> focused = focusState.hasFocus }
            .focusable()
            .semantics {
                liveRegion = if (message.severity == ToastSeverity.ERROR || message.requiresAcknowledgment) {
                    LiveRegionMode.Assertive
                } else {
                    LiveRegionMode.Polite
                }
                contentDescription = "${message.severity.name.lowercase()}: ${message.text}"
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = glyph, style = MuseHubTextStyles.Control, color = content)
            Spacer(Modifier.width(8.dp))
            Text(
                text = message.text,
                style = MuseHubTextStyles.Body,
                color = content,
                modifier = Modifier.weight(1f),
            )
        }
        if (message.requiresAcknowledgment) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                message.action?.let { action ->
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.ctaContainer)
                            .clickable {
                                action.onClick()
                                manager.dismiss(message.id)
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = action.label, style = MuseHubTextStyles.Control, color = colors.ctaOnContainer)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { manager.dismiss(message.id) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Dismiss",
                        style = MuseHubTextStyles.Control,
                        color = content,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
