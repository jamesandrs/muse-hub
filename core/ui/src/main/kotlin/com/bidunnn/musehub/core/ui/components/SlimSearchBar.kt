package com.bidunnn.musehub.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.bidunnn.musehub.core.ui.theme.MuseHubTextStyles
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@Composable
fun SlimSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val colors = MuseHubTheme.colors
    val shape = RoundedCornerShape(18.dp)

    val state = rememberTextFieldState(initialText = query)

    // Sync external query -> TextFieldState.
    // Sets the cursor to the end via `selection = TextRange(...)` instead of
    // placeCursorAtEnd(), which is not available in all Compose Foundation versions.
    LaunchedEffect(query) {
        if (state.text.toString() != query) {
            state.edit {
                replace(0, length, query)
                selection = TextRange(query.length)
            }
        }
    }

    // Observe TextFieldState changes -> notify parent.
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .collect { text ->
                if (text != query) {
                    onQueryChange(text)
                }
            }
    }

    Row(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(colors.bgSurface)
            .border(1.dp, colors.borderSubtle, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MuseSearchIcon(tint = colors.textTertiary, size = 15.dp)
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (state.text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MuseHubTextStyles.Body,
                    color = colors.textTertiary,
                    maxLines = 1,
                )
            }
            BasicTextField(
                state = state,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MuseHubTextStyles.Body.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.textPrimary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.text.isNotEmpty()) {
            Text(
                text = "Clear",
                style = MuseHubTextStyles.Meta,
                color = colors.textTertiary,
                modifier = Modifier.clickable {
                    state.edit { replace(0, length, "") }
                },
            )
        }
    }
}