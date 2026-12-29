package com.hexaapps.wristscope.core.design

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.hexaapps.wristscope.domain.calculations.GaugeScale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class NeedleStyle {
    /** Long tapered needle on a hub, as on a level meter. */
    FULL,

    /** Short pointer on the tick ring that leaves labels and centre free. */
    RIM,

    /** Fine laboratory needle with a counterweight. */
    FINE,
}

/** A coloured band; bounds are in scale units. */
data class DialZone(val from: Double, val to: Double, val color: Color)

data class DialStyle(
    val startAngle: Float,
    val sweep: Float,
    val needle: NeedleStyle,
    val tickColor: Color,
    val needleColor: Color,
    val labelSize: Float = 0.062f,
    val showTrail: Boolean = false,
)

/**
 * Circular instrument. Ticks, labels, zones and needle all use [GaugeScale.fraction], so the needle
 * always points at the number it represents.
 *
 * Only the needle layer redraws while measuring; the printed face is cached.
 */
@Composable
fun Dial(
    scale: GaugeScale,
    value: Double?,
    style: DialStyle,
    description: String,
    modifier: Modifier = Modifier,
    zones: List<DialZone> = emptyList(),
    marker: Double? = null,
    showLabels: Boolean = true,
) {
    val colors = LocalInstrumentColors.current
    val measurer = rememberTextMeasurer()
    // Critically damped: overshoot would show a level that was never measured.
    val needle by animateFloatAsState(
        targetValue = value?.let { scale.fraction(it).toFloat() } ?: 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "needle",
    )
    val needlePath = remember { Path() }

    Box(modifier.aspectRatio(1f).semantics { contentDescription = description }, Alignment.Center) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val radius = min(size.width, size.height) / 2
                val labels = if (!showLabels) emptyList() else (0..scale.majorCount).map { i ->
                    val number = scale.min + i * scale.majorStep
                    val text = if (scale.majorStep < 1) "%.1f".format(number) else number.roundToInt().toString()
                    measurer.measure(
                        text,
                        TextStyle(
                            color = style.tickColor,
                            fontSize = (radius * 2 * style.labelSize / density / fontScale).sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
                val glow = Brush.radialGradient(
                    0f to Color(0xFF12181E), 0.75f to Color(0xFF080A0D), 1f to Color.Black,
                    center = Offset(size.width / 2, size.height / 2), radius = radius,
                )
                onDrawBehind {
                    drawCircle(glow, radius)
                    drawArc(colors.faint, radius * 0.965f, radius * 0.012f, style.startAngle, style.sweep)
                    zones.forEach { zone ->
                        val from = scale.fraction(zone.from).toFloat()
                        val to = scale.fraction(zone.to).toFloat()
                        drawArc(
                            zone.color, radius * 0.95f, radius * 0.045f,
                            style.startAngle + style.sweep * from, style.sweep * (to - from),
                        )
                    }
                    val steps = scale.majorCount * scale.minorPerMajor
                    for (i in 0..steps) {
                        val major = i % scale.minorPerMajor == 0
                        val angle = style.startAngle + style.sweep * i / steps
                        drawLine(
                            if (major) style.tickColor else style.tickColor.copy(alpha = 0.5f),
                            polar(angle, radius * 0.91f),
                            polar(angle, radius * if (major) 0.80f else 0.86f),
                            strokeWidth = radius * if (major) 0.022f else 0.010f,
                        )
                    }
                    labels.forEachIndexed { i, layout ->
                        val at = polar(style.startAngle + style.sweep * i / scale.majorCount, radius * 0.68f)
                        drawText(layout, topLeft = at - Offset(layout.size.width / 2f, layout.size.height / 2f))
                    }
                }
            },
        )
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2
            // Parked and dimmed means "no reading", never "zero".
            val color = if (value == null) colors.faint else style.needleColor
            if (style.showTrail && value != null) {
                drawArc(style.needleColor.copy(alpha = 0.85f), radius * 0.95f, radius * 0.04f, style.startAngle, style.sweep * needle)
            }
            marker?.let { drawMarker(style.startAngle + style.sweep * scale.fraction(it).toFloat(), radius, colors.warning) }
            drawNeedle(style.needle, style.startAngle + style.sweep * needle, radius, color, needlePath)
        }
    }
}

private fun DrawScope.polar(angle: Float, distance: Float): Offset {
    val radians = Math.toRadians(angle.toDouble())
    return Offset(center.x + distance * cos(radians).toFloat(), center.y + distance * sin(radians).toFloat())
}

private fun DrawScope.drawArc(color: Color, radius: Float, width: Float, start: Float, sweep: Float) {
    val r = radius - width / 2
    drawArc(
        color, start, sweep, useCenter = false,
        topLeft = center - Offset(r, r), size = Size(r * 2, r * 2), style = Stroke(width),
    )
}

private fun DrawScope.drawMarker(angle: Float, radius: Float, color: Color) = rotate(angle, center) {
    val tip = center.x + radius * 0.90f
    val path = Path().apply {
        moveTo(tip, center.y)
        lineTo(tip + radius * 0.09f, center.y - radius * 0.045f)
        lineTo(tip + radius * 0.09f, center.y + radius * 0.045f)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawNeedle(style: NeedleStyle, angle: Float, radius: Float, color: Color, path: Path) =
    rotate(angle, center) {
        val (cx, cy) = center
        when (style) {
            NeedleStyle.FULL -> {
                path.reset()
                path.moveTo(cx, cy - radius * 0.028f)
                path.lineTo(cx + radius * 0.86f, cy - radius * 0.006f)
                path.lineTo(cx + radius * 0.86f, cy + radius * 0.006f)
                path.lineTo(cx, cy + radius * 0.028f)
                path.close()
                drawPath(path, color)
                drawCircle(Color(0xFF2A323A), radius * 0.075f)
                drawCircle(color, radius * 0.03f)
            }
            NeedleStyle.RIM -> drawRoundRect(
                color,
                topLeft = Offset(cx + radius * 0.775f, cy - radius * 0.024f),
                size = Size(radius * 0.19f, radius * 0.048f),
                cornerRadius = CornerRadius(radius * 0.024f),
            )
            NeedleStyle.FINE -> {
                drawLine(color, Offset(cx - radius * 0.12f, cy), Offset(cx + radius * 0.88f, cy), radius * 0.014f, StrokeCap.Round)
                drawCircle(color, radius * 0.035f, Offset(cx - radius * 0.12f, cy))
                drawCircle(Color(0xFF2A323A), radius * 0.055f)
                drawCircle(color, radius * 0.02f)
            }
        }
    }
