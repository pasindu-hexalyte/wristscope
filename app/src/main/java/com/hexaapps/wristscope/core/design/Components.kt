package com.hexaapps.wristscope.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.hexaapps.wristscope.R
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SessionPhase

/** Scrolling page for lists: rotary input, scroll indicator and time come from the scaffold. */
@Composable
fun ListScreen(content: TransformingLazyColumnScope.() -> Unit) {
    val state = rememberTransformingLazyColumnState()
    ScreenScaffold(scrollState = state, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 36.dp)) { padding ->
        TransformingLazyColumn(
            state = state,
            contentPadding = padding,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

/**
 * Full-screen square area for an instrument face. [content] receives a unit equal to 1/192 of the
 * screen, the smallest round watch, so one layout fits every size.
 */
@Composable
fun Face(modifier: Modifier = Modifier, content: @Composable BoxScope.(unit: Dp) -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize(), Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Box(Modifier.size(side)) { content(side / 192) }
    }
}

/** Places a face element with its centre at a fixed height, in face units. */
@Composable
fun BoxScope.FaceSlot(unit: Dp, centerY: Float, centerX: Float = 96f, content: @Composable () -> Unit) {
    Box(
        Modifier.align(Alignment.Center).offset(unit * (centerX - 96f), unit * (centerY - 96f)),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
fun FaceLabel(text: String, style: TextStyle, modifier: Modifier = Modifier) =
    Text(text, modifier, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)

@Composable
fun FaceStat(label: String, value: String, unit: Dp) {
    val colors = LocalInstrumentColors.current
    Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        FaceLabel(label, faceText(unit * 8.5f, colors.muted))
        FaceLabel(value, faceText(unit * 12.5f, colors.text, FontWeight.SemiBold))
    }
}

@Composable
fun statusColor(status: SensorStatus): Color {
    val colors = LocalInstrumentColors.current
    return when (status) {
        SensorStatus.MEASURING -> colors.normal
        SensorStatus.READY -> colors.muted
        SensorStatus.WAITING, SensorStatus.SIGNAL_LOST, SensorStatus.PERMISSION_REQUIRED -> colors.warning
        SensorStatus.UNAVAILABLE, SensorStatus.ERROR -> colors.critical
    }
}

fun statusLabel(status: SensorStatus, phase: SessionPhase): String = when {
    status == SensorStatus.ERROR -> "Error"
    phase == SessionPhase.PAUSED -> "Paused"
    status == SensorStatus.MEASURING -> "Live"
    status == SensorStatus.WAITING -> "Waiting"
    status == SensorStatus.SIGNAL_LOST -> "No signal"
    status == SensorStatus.PERMISSION_REQUIRED -> "Needs access"
    status == SensorStatus.UNAVAILABLE -> "No sensor"
    else -> "Ready"
}

@Composable
fun StatusDot(status: SensorStatus, size: Dp) =
    Box(Modifier.size(size).clip(CircleShape).background(statusColor(status)))

/** Instrument name with a live indicator, shared by all digital faces. */
@Composable
fun DigitalHeader(name: String, state: MonitorState<*>, unit: Dp) {
    val colors = LocalInstrumentColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(unit * 4)) {
        StatusDot(state.status, unit * 6)
        FaceLabel("$name  ${statusLabel(state.status, state.phase).uppercase()}", faceText(unit * 9.5f, colors.muted))
    }
}

/** The one control that must always be reachable: start, pause or resume. */
@Composable
fun PrimaryControl(phase: SessionPhase, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val running = phase == SessionPhase.RUNNING
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(48.dp),
        colors = if (running) IconButtonDefaults.filledTonalIconButtonColors() else IconButtonDefaults.filledIconButtonColors(),
    ) {
        Icon(
            painterResource(if (running) R.drawable.ic_pause else R.drawable.ic_play),
            contentDescription = when (phase) {
                SessionPhase.IDLE -> "Start"
                SessionPhase.RUNNING -> "Pause"
                SessionPhase.PAUSED -> "Resume"
            },
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.fillMaxWidth().padding(top = 8.dp),
    style = MaterialTheme.typography.labelMedium,
    color = LocalInstrumentColors.current.accent,
    textAlign = TextAlign.Center,
)

@Composable
fun BodyText(text: String, modifier: Modifier = Modifier, color: Color = LocalInstrumentColors.current.muted) =
    Text(
        text,
        modifier.fillMaxWidth().padding(horizontal = 14.dp),
        style = MaterialTheme.typography.bodySmall,
        color = color,
        textAlign = TextAlign.Center,
    )

@Composable
fun StatRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = LocalInstrumentColors.current.text) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 14.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = LocalInstrumentColors.current.muted)
        Text(
            // Word joiners keep units such as km/h and m/s² on one line.
            value.replace("/", "\u2060/\u2060"),
            Modifier.weight(1f).padding(start = 8.dp),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = valueColor,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
fun ProgressLine(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(LocalInstrumentColors.current.faint)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).background(color))
    }
}
