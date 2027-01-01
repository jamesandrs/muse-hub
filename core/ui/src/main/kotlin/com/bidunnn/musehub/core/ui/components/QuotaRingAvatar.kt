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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bidunnn.musehub.core.ui.theme.MuseHubTheme

enum class QuotaRingTone {
    OK,
    REVIEW,
    DANGER,
    NEUTRAL,
}

data class QuotaRingResolved(
    val clampedPercent: Int?,
    val tone: QuotaRingTone,
    val contentDescription: String,
)

object QuotaRingSemantics {
    fun resolve(
        displayName: String,
        quotaPercent: Int?,
        isSleeping: Boolean,
        isAwaitingResetSync: Boolean = false,
        isStale: Boolean = false,
    ): QuotaRingResolved {
        val clamped = quotaPercent?.coerceIn(0, 100)
        val tone = when {
            isSleeping || clamped == null || isStale -> QuotaRingTone.NEUTRAL
            clamped == 0 -> QuotaRingTone.DANGER
            clamped < 20 -> QuotaRingTone.REVIEW
            else -> QuotaRingTone.OK
        }
        val baseDesc = if (clamped != null) {
            "$displayName, $clamped% weekly quota remaining"
        } else {
            "$displayName, weekly quota unavailable"
        }
        val desc = when {
            isAwaitingResetSync && clamped != null -> "$baseDesc, reset sync pending"
            isStale && clamped != null -> "$baseDesc, stale reading"
            else -> baseDesc
        }
        return QuotaRingResolved(
            clampedPercent = clamped,
            tone = tone,
            contentDescription = desc,
        )
    }
}

@Composable
fun QuotaRingAvatar(
    displayName: String,
    quotaPercent: Int?,
    isSleeping: Boolean,
    avatarTint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    avatarUri: String? = null,
    avatarLocalPath: String? = null,
    avatarCacheKey: String? = null,
    isAwaitingResetSync: Boolean = false,
    isStale: Boolean = false,
) {
    val colors = MuseHubTheme.colors
    val photo by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = avatarLocalPath,
        key2 = avatarCacheKey,
        key3 = avatarUri,
    ) {
        val local = AvatarLocalCache.load(avatarLocalPath, avatarCacheKey)
        value = local ?: AvatarLocalCache.loadDataUrl(avatarUri)
    }
    val resolved = QuotaRingSemantics.resolve(
        displayName = displayName,
        quotaPercent = quotaPercent,
        isSleeping = isSleeping,
        isAwaitingResetSync = isAwaitingResetSync,
        isStale = isStale,
    )
    val ringColor = when (resolved.tone) {
        QuotaRingTone.OK -> colors.statusOk
        QuotaRingTone.REVIEW -> colors.statusReview
        QuotaRingTone.DANGER -> colors.statusDanger
        QuotaRingTone.NEUTRAL -> colors.borderStrong
    }
    val clamped = resolved.clampedPercent
    val initials = displayName.trim().split(Regex("""\s+""")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").ifEmpty { "M" }
    Box(
        modifier = modifier.size(size).semantics { contentDescription = resolved.contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = 2.2.dp.toPx()
            drawArc(colors.borderSubtle, 0f, 360f, false, style = Stroke(stroke))
            when {
                resolved.tone == QuotaRingTone.DANGER -> {
                    // Full danger outline makes 0% exceeded unmistakably distinct from null/sleeping.
                    drawArc(ringColor, -90f, 360f, false, style = Stroke(stroke))
                }
                clamped != null && clamped > 0 && !isStale -> {
                    drawArc(ringColor, -90f, 360f * (clamped / 100f), false, style = Stroke(stroke, cap = StrokeCap.Round))
                }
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
                    bitmap = photo!!,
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
