package com.washerbug.haptics.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.washerbug.haptics.haptics.InterpolatedReading
import com.washerbug.haptics.haptics.OutputMode
import com.washerbug.haptics.ui.theme.GeistMonoFontFamily
import com.washerbug.haptics.ui.theme.LocalReducedMotion
import com.washerbug.haptics.ui.theme.WasherBugColors
import java.util.Locale
import kotlin.math.max

private val UiEaseOut = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

val CardRadius = 18.dp
val ControlRadius = 14.dp
val PillRadius = 999.dp

@Composable
fun Modifier.pressScale(pressed: Boolean): Modifier {
    val reducedMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) 0.985f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 90, easing = UiEaseOut),
        label = "pressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun BackNavButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = if (pressed) WasherBugColors.PaleTeal else WasherBugColors.CardWhite,
        animationSpec = if (reducedMotion) snap() else tween(90, easing = UiEaseOut),
        label = "backBg",
    )
    Row(
        modifier = modifier
            .pressScale(pressed)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(ControlRadius))
            .background(bg)
            .border(1.dp, WasherBugColors.Rule, RoundedCornerShape(ControlRadius))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BackArrowGlyph(color = WasherBugColors.DeepTeal, size = 18.dp)
        Text(
            text = "Home",
            style = MaterialTheme.typography.labelLarge,
            color = WasherBugColors.DeepTeal,
        )
    }
}

@Composable
fun OutputModeSegment(
    mode: OutputMode,
    onModeSelected: (OutputMode) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val outerShape = RoundedCornerShape(ControlRadius)
    Row(
        modifier = modifier
            .clip(outerShape)
            .background(WasherBugColors.PaleTeal)
            .border(1.dp, WasherBugColors.Rule, outerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutputMode.entries.forEach { option ->
            val isSelected = option == mode
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val bg by animateColorAsState(
                targetValue = when {
                    isSelected && pressed -> WasherBugColors.DeepTealPressed
                    isSelected -> WasherBugColors.DeepTeal
                    pressed -> WasherBugColors.PaleTealPressed
                    else -> Color.Transparent
                },
                animationSpec = if (reducedMotion) snap() else tween(120, easing = UiEaseOut),
                label = "modeBg",
            )
            val fg = if (isSelected) WasherBugColors.OnTeal else WasherBugColors.DeepTeal
            Box(
                modifier = Modifier
                    .then(if (compact) Modifier else Modifier.weight(1f))
                    .pressScale(pressed)
                    .defaultMinSize(minWidth = if (compact) 74.dp else 96.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
                    .semantics { selected = isSelected }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.RadioButton,
                        onClick = { onModeSelected(option) },
                    )
                    .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = fg,
                )
            }
        }
    }
}

@Composable
fun WasherBugActionButton(
    text: String,
    onClick: () -> Unit,
    isDestructive: Boolean = false,
    leadingGlyph: @Composable (Color) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = when {
            isDestructive && pressed -> WasherBugColors.StopRedPressed
            isDestructive -> WasherBugColors.StopRed
            pressed -> WasherBugColors.DeepTealPressed
            else -> WasherBugColors.DeepTeal
        },
        animationSpec = if (reducedMotion) snap() else tween(90, easing = UiEaseOut),
        label = "actionBg",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(pressed)
            .defaultMinSize(minHeight = 56.dp)
            .clip(RoundedCornerShape(ControlRadius))
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingGlyph(WasherBugColors.OnTeal)
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = WasherBugColors.OnTeal,
        )
    }
}

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CardRadius),
        color = WasherBugColors.CardWhite,
        border = BorderStroke(1.dp, WasherBugColors.Rule),
        shadowElevation = 0.dp,
    ) {
        content()
    }
}

@Composable
fun VibrationTraceChart(
    window: List<InterpolatedReading>,
    maxScaleMg: Double,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val yMax = max(maxScaleMg * 1.15, 5.0)
    val latest = window.lastOrNull()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Vibration trace (mg)",
                style = MaterialTheme.typography.titleMedium,
                color = WasherBugColors.Ink,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (isPlaying) WasherBugColors.DeepTeal else WasherBugColors.Rule,
                        ),
                )
                Text(
                    text = if (isPlaying) "Replaying" else "Paused",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isPlaying) WasherBugColors.DeepTeal else WasherBugColors.InkMuted,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(188.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(WasherBugColors.OffWhite)
                .border(1.dp, WasherBugColors.Rule, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .semantics { contentDescription = "Scrolling vibration trace of x, y, z and total milli-g" },
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .padding(top = 18.dp, bottom = 18.dp),
            ) {
                val w = size.width
                val h = size.height
                val gridLines = 4
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                for (i in 0..gridLines) {
                    val y = h * (i.toFloat() / gridLines)
                    drawLine(
                        color = WasherBugColors.Rule,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = if (i == 0 || i == gridLines) null else dash,
                    )
                }

                if (window.size >= 2) {
                    fun drawSeries(
                        color: Color,
                        strokeWidthDp: Dp,
                        extractor: (InterpolatedReading) -> Double,
                    ) {
                        val path = Path()
                        window.forEachIndexed { idx, reading ->
                            val x = w * (idx.toFloat() / (window.lastIndex).coerceAtLeast(1))
                            val ratio = (extractor(reading) / yMax).toFloat().coerceIn(0f, 1f)
                            val y = h - (ratio * h)
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(
                                width = strokeWidthDp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }

                    // Draw axes beneath total magnitude
                    drawSeries(WasherBugColors.MutedTeal, 1.5.dp) { it.zMg }
                    drawSeries(WasherBugColors.SoftTeal, 1.5.dp) { it.yMg }
                    drawSeries(WasherBugColors.MidTeal, 1.8.dp) { it.xMg }
                    drawSeries(WasherBugColors.DeepTeal, 2.8.dp) { it.totalMg }

                    // Live marker on right edge
                    val last = window.last()
                    val lastRatio = (last.totalMg / yMax).toFloat().coerceIn(0f, 1f)
                    val lastY = h - (lastRatio * h)
                    drawCircle(
                        color = WasherBugColors.CardWhite,
                        radius = 5.5.dp.toPx(),
                        center = Offset(w - 2.dp.toPx(), lastY),
                    )
                    drawCircle(
                        color = WasherBugColors.DeepTeal,
                        radius = 3.5.dp.toPx(),
                        center = Offset(w - 2.dp.toPx(), lastY),
                    )
                }
            }

            // Y-axis top & bottom scale markers
            Text(
                text = String.format(Locale.US, "%.0f mg", yMax),
                style = MaterialTheme.typography.labelSmall,
                color = WasherBugColors.InkMuted,
                modifier = Modifier.align(Alignment.TopStart),
            )
            Text(
                text = "0 mg",
                style = MaterialTheme.typography.labelSmall,
                color = WasherBugColors.InkMuted,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Live x / y / z / total legend row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            AxisReadout("Total", latest?.totalMg ?: 0.0, WasherBugColors.DeepTeal)
            AxisReadout("X", latest?.xMg ?: 0.0, WasherBugColors.MidTeal)
            AxisReadout("Y", latest?.yMg ?: 0.0, WasherBugColors.SoftTeal)
            AxisReadout("Z", latest?.zMg ?: 0.0, WasherBugColors.MutedTeal)
        }
    }
}

@Composable
private fun AxisReadout(label: String, valueMg: Double, dotColor: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = WasherBugColors.InkMuted,
            )
        }
        Text(
            text = String.format(Locale.US, "%.1f", valueMg),
            fontFamily = GeistMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = WasherBugColors.Ink,
        )
    }
}

@Composable
fun BackArrowGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val midY = this.size.height / 2f
        val left = this.size.width * 0.22f
        val right = this.size.width * 0.78f
        val head = this.size.width * 0.28f
        drawLine(color, Offset(right, midY), Offset(left, midY), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val chevron = Path().apply {
            moveTo(left + head, midY - head)
            lineTo(left, midY)
            lineTo(left + head, midY + head)
        }
        drawPath(chevron, color, style = stroke)
    }
}

@Composable
fun PlayGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.24f, this@Canvas.size.height * 0.16f)
            lineTo(this@Canvas.size.width * 0.84f, this@Canvas.size.height * 0.50f)
            lineTo(this@Canvas.size.width * 0.24f, this@Canvas.size.height * 0.84f)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
fun StopGlyph(color: Color, size: Dp = 16.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val pad = this.size.width * 0.16f
        drawRoundRect(
            color = color,
            topLeft = Offset(pad, pad),
            size = Size(this.size.width - pad * 2f, this.size.height - pad * 2f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
        )
    }
}

@Composable
fun WasherGlyph(color: Color, size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 2.dp.toPx()
        val pad = sw
        val w = this.size.width - pad * 2
        val h = this.size.height - pad * 2
        drawRoundRect(
            color = color,
            topLeft = Offset(pad, pad),
            size = Size(w, h),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            style = Stroke(width = sw),
        )
        // Top control bar dots
        drawCircle(color, radius = 1.6.dp.toPx(), center = Offset(pad + w * 0.26f, pad + h * 0.20f))
        drawCircle(color, radius = 1.6.dp.toPx(), center = Offset(pad + w * 0.44f, pad + h * 0.20f))
        // Drum ring
        val drumCenter = Offset(this.size.width / 2f, pad + h * 0.62f)
        drawCircle(color, radius = w * 0.27f, center = drumCenter, style = Stroke(width = sw))
        // Wave inside drum
        val wave = Path().apply {
            moveTo(drumCenter.x - w * 0.16f, drumCenter.y + h * 0.04f)
            quadraticTo(drumCenter.x - w * 0.06f, drumCenter.y - h * 0.06f, drumCenter.x, drumCenter.y + h * 0.03f)
            quadraticTo(drumCenter.x + w * 0.08f, drumCenter.y + h * 0.11f, drumCenter.x + w * 0.16f, drumCenter.y + h * 0.02f)
        }
        drawPath(wave, color, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun DryerGlyph(color: Color, size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 2.dp.toPx()
        val pad = sw
        val w = this.size.width - pad * 2
        val h = this.size.height - pad * 2
        drawRoundRect(
            color = color,
            topLeft = Offset(pad, pad),
            size = Size(w, h),
            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
            style = Stroke(width = sw),
        )
        drawCircle(color, radius = 1.6.dp.toPx(), center = Offset(pad + w * 0.74f, pad + h * 0.20f))
        val drumCenter = Offset(this.size.width / 2f, pad + h * 0.62f)
        drawCircle(color, radius = w * 0.27f, center = drumCenter, style = Stroke(width = sw))
        // Tumble baffle arcs inside drum
        val r = w * 0.14f
        drawArc(
            color = color,
            startAngle = -30f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(drumCenter.x - r, drumCenter.y - r),
            size = Size(r * 2, r * 2),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
        )
        drawArc(
            color = color,
            startAngle = 150f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(drumCenter.x - r, drumCenter.y - r),
            size = Size(r * 2, r * 2),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
fun ManualGlyph(color: Color, size: Dp = 28.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sw = 2.dp.toPx()
        val y1 = this.size.height * 0.28f
        val y2 = this.size.height * 0.52f
        val y3 = this.size.height * 0.76f
        val left = this.size.width * 0.15f
        val right = this.size.width * 0.85f
        drawLine(color, Offset(left, y1), Offset(right, y1), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(left, y2), Offset(right, y2), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(left, y3), Offset(right, y3), strokeWidth = sw, cap = StrokeCap.Round)
        drawCircle(color, radius = 3.2.dp.toPx(), center = Offset(this.size.width * 0.36f, y1))
        drawCircle(color, radius = 3.2.dp.toPx(), center = Offset(this.size.width * 0.66f, y2))
        drawCircle(color, radius = 3.2.dp.toPx(), center = Offset(this.size.width * 0.45f, y3))
    }
}

@Composable
fun ChevronRightGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(this@Canvas.size.width * 0.35f, this@Canvas.size.height * 0.22f)
            lineTo(this@Canvas.size.width * 0.68f, this@Canvas.size.height * 0.50f)
            lineTo(this@Canvas.size.width * 0.35f, this@Canvas.size.height * 0.78f)
        }
        drawPath(path, color, style = stroke)
    }
}
