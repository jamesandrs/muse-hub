package com.bidunnn.musehub.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

@Composable
fun QuotaRingAvatar(
    displayName: String,
    quotaPercent: Int?,
    isSleeping: Boolean,
    avatarTint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    avatarUri: String? = null,
) {
    val colors = MuseHubTheme.colors
    val photo = remember(avatarUri) { AvatarDataUrl.decodeOrNull(avatarUri) }
    val clamped = quotaPercent?.coerceIn(0, 100)
    val ringColor = when {
        isSleeping || clamped == null -> colors.borderStrong
        clamped < 20 -> colors.statusReview
        else -> colors.statusOk
    }
    val desc = if (clamped != null) "$displayName, $clamped percent weekly quota remaining" else displayName
    val initials = displayName.trim().split(Regex("""\s+""")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifEmpty { "M" }
    Box(
        modifier = modifier.size(size).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = 2.2.dp.toPx()
            drawArc(colors.borderSubtle, 0f, 360f, false, style = Stroke(stroke))
            if (clamped != null && clamped > 0) {
                drawArc(ringColor, -90f, 360f * (clamped / 100f), false, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Box(
            modifier = Modifier
                .padding(4.dp)
                .matchParentSize()
                .clip(CircleShape)
                .alpha(if (isSleeping) 0.45f else 1f)
                .background(avatarTint),
            contentAlignment = Alignment.Center,
        ) {
            if (photo != null) {
                Image(
                    bitmap = photo,
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(text = initials, color = Color.White, fontSize = (size.value * 0.30f).sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
