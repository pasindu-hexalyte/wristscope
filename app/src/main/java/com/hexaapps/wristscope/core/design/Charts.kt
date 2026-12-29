package com.hexaapps.wristscope.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max

/** Line chart scaled to its data, with at least [minimumSpan] so noise is not magnified. */
@Composable
fun LineChart(
    values: List<Float>,
    color: Color,
    description: String,
    modifier: Modifier = Modifier,
    minimumSpan: Float = 1f,
    zeroBased: Boolean = false,
    threshold: Float? = null,
) {
    val colors = LocalInstrumentColors.current
    Canvas(modifier.semantics { contentDescription = description }) {
        drawLine(colors.faint, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        if (values.size < 2) return@Canvas
        val low = if (zeroBased) 0f else values.min()
        val high = max(values.max(), low + minimumSpan)
        fun y(value: Float) = size.height * (1 - (value - low) / (high - low))
        threshold?.takeIf { it in low..high }?.let {
            drawLine(colors.warning.copy(alpha = 0.7f), Offset(0f, y(it)), Offset(size.width, y(it)), 1.dp.toPx())
        }
        val step = size.width / (values.size - 1)
        val line = Path()
        values.forEachIndexed { i, value -> if (i == 0) line.moveTo(0f, y(value)) else line.lineTo(i * step, y(value)) }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent)))
        drawPath(line, color, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
    }
}

/** Signed signal around a centre line. */
@Composable
fun Waveform(values: List<Float>, color: Color, modifier: Modifier = Modifier, minimumRange: Float = 0.5f) {
    val colors = LocalInstrumentColors.current
    Canvas(modifier.semantics { contentDescription = "Live waveform" }) {
        val middle = size.height / 2
        drawLine(colors.faint, Offset(0f, middle), Offset(size.width, middle), 1.dp.toPx())
        if (values.size < 2) return@Canvas
        val range = max(values.maxOf { abs(it) }, minimumRange)
        val step = size.width / (values.size - 1)
        val line = Path()
        values.forEachIndexed { i, value ->
            val y = middle - value / range * middle * 0.95f
            if (i == 0) line.moveTo(0f, y) else line.lineTo(i * step, y)
        }
        drawPath(line, color, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
    }
}

/** Relative magnitudes, 0..1, lowest frequency first. */
@Composable
fun SpectrumBars(magnitudes: List<Float>, color: Color, modifier: Modifier = Modifier) {
    val colors = LocalInstrumentColors.current
    Canvas(modifier.semantics { contentDescription = "Relative frequency spectrum" }) {
        drawLine(colors.faint, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        if (magnitudes.isEmpty()) return@Canvas
        val slot = size.width / magnitudes.size
        magnitudes.forEachIndexed { i, m ->
            val height = size.height * m.coerceIn(0f, 1f)
            drawRect(color, Offset(i * slot + slot * 0.15f, size.height - height), Size(slot * 0.7f, height))
        }
    }
}
