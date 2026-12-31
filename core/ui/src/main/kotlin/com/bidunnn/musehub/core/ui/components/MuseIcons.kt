package com.bidunnn.musehub.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun MuseGridIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val stroke = Stroke(width = s * 0.085f)
        val box = s * 0.30f
        val cr = CornerRadius(s * 0.07f)
        listOf(0.14f to 0.14f, 0.56f to 0.14f, 0.14f to 0.56f, 0.56f to 0.56f).forEach { (x, y) ->
            drawRoundRect(tint, Offset(s * x, s * y), Size(box, box), cr, stroke)
        }
    }
}

@Composable
fun MuseInboxIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.085f
        drawRoundRect(tint, Offset(s * 0.12f, s * 0.18f), Size(s * 0.76f, s * 0.64f), CornerRadius(s * 0.12f), Stroke(sw))
        val path = Path().apply {
            moveTo(s * 0.14f, s * 0.54f)
            lineTo(s * 0.36f, s * 0.54f)
            lineTo(s * 0.50f, s * 0.66f)
            lineTo(s * 0.64f, s * 0.54f)
            lineTo(s * 0.86f, s * 0.54f)
        }
        drawPath(path, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun MuseShieldIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val path = Path().apply {
            moveTo(s * 0.50f, s * 0.10f)
            lineTo(s * 0.84f, s * 0.24f)
            lineTo(s * 0.80f, s * 0.58f)
            lineTo(s * 0.50f, s * 0.90f)
            lineTo(s * 0.20f, s * 0.58f)
            lineTo(s * 0.16f, s * 0.24f)
            close()
        }
        drawPath(path, tint, style = Stroke(s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun MuseMoreIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val r = s * 0.085f
        listOf(0.22f, 0.50f, 0.78f).forEach { x ->
            drawCircle(tint, radius = r, center = Offset(s * x, s * 0.50f))
        }
    }
}

@Composable
fun MuseSearchIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.10f
        drawCircle(tint, radius = s * 0.28f, center = Offset(s * 0.42f, s * 0.42f), style = Stroke(sw))
        drawLine(tint, Offset(s * 0.62f, s * 0.62f), Offset(s * 0.86f, s * 0.86f), sw, StrokeCap.Round)
    }
}

@Composable
fun MusePlusIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.11f
        drawLine(tint, Offset(s * 0.20f, s * 0.50f), Offset(s * 0.80f, s * 0.50f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.50f, s * 0.20f), Offset(s * 0.50f, s * 0.80f), sw, StrokeCap.Round)
    }
}

@Composable
fun MuseSplitIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.09f
        drawRoundRect(tint, Offset(s * 0.14f, s * 0.14f), Size(s * 0.72f, s * 0.72f), CornerRadius(s * 0.12f), Stroke(sw))
        drawLine(tint, Offset(s * 0.14f, s * 0.50f), Offset(s * 0.86f, s * 0.50f), sw)
    }
}

@Composable
fun MuseLockIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        drawRoundRect(tint, Offset(s * 0.20f, s * 0.44f), Size(s * 0.60f, s * 0.46f), CornerRadius(s * 0.10f))
        drawArc(tint, 180f, 180f, false, Offset(s * 0.30f, s * 0.14f), Size(s * 0.40f, s * 0.42f), style = Stroke(s * 0.11f, cap = StrokeCap.Round))
    }
}

@Composable
fun MusePinIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 13.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        drawCircle(tint, radius = s * 0.22f, center = Offset(s * 0.50f, s * 0.32f))
        drawLine(tint, Offset(s * 0.50f, s * 0.52f), Offset(s * 0.50f, s * 0.88f), s * 0.11f, StrokeCap.Round)
    }
}

@Composable
fun MuseSwapIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.10f
        drawLine(tint, Offset(s * 0.16f, s * 0.35f), Offset(s * 0.84f, s * 0.35f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.66f, s * 0.18f), Offset(s * 0.84f, s * 0.35f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.84f, s * 0.65f), Offset(s * 0.16f, s * 0.65f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.34f, s * 0.82f), Offset(s * 0.16f, s * 0.65f), sw, StrokeCap.Round)
    }
}

@Composable
fun MuseChevronRightIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val path = Path().apply {
            moveTo(s * 0.36f, s * 0.22f)
            lineTo(s * 0.66f, s * 0.50f)
            lineTo(s * 0.36f, s * 0.78f)
        }
        drawPath(path, tint, style = Stroke(s * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun MuseChevronDownIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val path = Path().apply {
            moveTo(s * 0.22f, s * 0.36f)
            lineTo(s * 0.50f, s * 0.66f)
            lineTo(s * 0.78f, s * 0.36f)
        }
        drawPath(path, tint, style = Stroke(s * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun MuseAlertTriangleIcon(tint: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.10f
        val path = Path().apply {
            moveTo(s * 0.50f, s * 0.14f)
            lineTo(s * 0.88f, s * 0.82f)
            lineTo(s * 0.12f, s * 0.82f)
            close()
        }
        drawPath(path, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(tint, Offset(s * 0.50f, s * 0.38f), Offset(s * 0.50f, s * 0.58f), sw, StrokeCap.Round)
        drawCircle(tint, radius = sw * 0.6f, center = Offset(s * 0.50f, s * 0.70f))
    }
}
