package com.hexaapps.wristscope.features.history

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.Text
import com.hexaapps.wristscope.core.design.BodyText
import com.hexaapps.wristscope.core.design.LineChart
import com.hexaapps.wristscope.core.design.ListScreen
import com.hexaapps.wristscope.core.design.LocalInstrumentColors
import com.hexaapps.wristscope.core.design.SectionLabel
import com.hexaapps.wristscope.core.design.StatRow
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.MetricKey
import com.hexaapps.wristscope.domain.models.SoundScale
import com.hexaapps.wristscope.domain.usecases.ExportFormat

@Composable
fun HistoryScreen(state: HistoryState, settings: AppSettings, onFilter: () -> Unit, onOpen: (Long) -> Unit) = ListScreen {
    item { ListHeader { Text("History") } }
    item {
        Button(
            onClick = onFilter,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true),
            secondaryLabel = { Text("Tap to filter") },
        ) { Text(state.filter?.let(Format::title) ?: "All instruments") }
    }
    val sessions = state.sessions ?: return@ListScreen
    if (sessions.isEmpty()) {
        item { BodyText("No saved sessions. Start an instrument and stop it to save one here.") }
        return@ListScreen
    }
    // Trends only make sense within one instrument, and sound only within one reference scale.
    val trend = if (state.filter == null) emptyList() else {
        sessions.filter { it.calibration == sessions.first().calibration }.take(20).reversed()
            .mapNotNull { if (it.type == InstrumentType.SPEED) it.maximum else it.average }
    }
    if (trend.size >= 2) {
        item {
            LineChart(
                trend.map { it.toFloat() }, LocalInstrumentColors.current.accent,
                "Trend of the last ${trend.size} sessions",
                Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp),
            )
        }
        item { BodyText("Last ${trend.size} sessions, oldest first") }
    }
    sessions.forEach { session ->
        item(key = session.id) {
            Button(
                onClick = { onOpen(session.id) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.filledTonalButtonColors(),
                secondaryLabel = { Text("${Format.dateTime(session.startedAtMs)}  ${Format.duration(session.durationMs)}") },
            ) { Text(Format.headline(session, settings.speedUnit, settings.accelerationUnit), maxLines = 1) }
        }
    }
}

@Composable
fun SummaryScreen(
    state: SummaryState,
    settings: AppSettings,
    onExport: (ExportFormat) -> Unit,
    onDelete: () -> Unit,
    onDeleted: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(state.deleted) { if (state.deleted) onDeleted() }
    val session = state.session
    ListScreen {
        if (session == null) return@ListScreen
        item { ListHeader { Text(Format.title(session.type)) } }
        item { BodyText("${Format.dateTime(session.startedAtMs)}, ${Format.duration(session.durationMs)}") }
        if (!session.completed) {
            item {
                BodyText(
                    "Interrupted. The system closed the app before this session was stopped.",
                    color = LocalInstrumentColors.current.warning,
                )
            }
        }
        rows(session, settings).forEach { (label, value) -> item { StatRow(label, value) } }
        item {
            val factor = when (session.type) {
                InstrumentType.SOUND -> 1.0
                InstrumentType.SPEED -> settings.speedUnit.perMps
                InstrumentType.VIBRATION -> settings.accelerationUnit.perMps2
            }
            LineChart(
                state.points.map { (it.average * factor).toFloat() }, LocalInstrumentColors.current.accent,
                "Session chart", Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp, vertical = 4.dp),
                minimumSpan = if (session.type == InstrumentType.SOUND) 10f else 0.1f,
                zeroBased = session.type != InstrumentType.SOUND,
            )
        }
        item { SectionLabel("Setup") }
        setup(session).forEach { (label, value) -> item { StatRow(label, value) } }
        item { SectionLabel("Export to watch") }
        state.exportResult?.let { item { BodyText(it, color = LocalInstrumentColors.current.text) } }
        ExportFormat.entries.forEach { format ->
            item {
                Button(
                    onClick = { onExport(format) },
                    enabled = !state.exporting,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                ) { Text("Save ${format.name}") }
            }
        }
        item {
            Button(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalInstrumentColors.current.critical),
            ) { Text("Delete session") }
        }
    }
    AlertDialog(
        visible = confirmDelete,
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete this session?", textAlign = TextAlign.Center) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                confirmDelete = false
                onDelete()
            })
        },
        dismissButton = { AlertDialogDefaults.DismissButton(onClick = { confirmDelete = false }) },
    )
}

private fun scaleOf(session: MeasurementSession) =
    SoundScale.entries.firstOrNull { it.name == session.calibration } ?: SoundScale.ESTIMATED

private fun rows(s: MeasurementSession, settings: AppSettings): List<Pair<String, String>> = when (s.type) {
    InstrumentType.SOUND -> {
        val scale = scaleOf(s)
        val unit = if (scale == SoundScale.DBFS) "dBFS" else "dB"
        fun level(value: Double?) = "${Format.level(value, scale)} $unit"
        listOfNotNull(
            "Average Leq" to level(s.average),
            "Maximum" to level(s.maximum),
            "Minimum" to level(s.minimum),
            s.metrics[MetricKey.PEAK_LEVEL]?.let { "Peak (C)" to level(it) },
            s.metrics[MetricKey.DOSE]?.let { "Dose, estimate" to Format.dose(it) },
            s.metrics[MetricKey.TWA]?.let { "TWA, estimate" to level(it) },
        )
    }
    InstrumentType.SPEED -> {
        val unit = settings.speedUnit
        listOf(
            "Maximum" to "${Format.speed(s.maximum, unit)} ${unit.label}",
            "Average" to "${Format.speed(s.average, unit)} ${unit.label}",
            "Distance" to Format.distance(s.metrics[MetricKey.DISTANCE], unit),
        )
    }
    InstrumentType.VIBRATION -> {
        val unit = settings.accelerationUnit
        fun acceleration(value: Double?) = "${Format.acceleration(value, unit)} ${unit.label}"
        listOf(
            "Session RMS" to acceleration(s.average),
            "Highest RMS" to acceleration(s.maximum),
            "Lowest RMS" to acceleration(s.minimum),
            "Peak" to acceleration(s.metrics[MetricKey.PEAK_ACCELERATION]),
            "Dominant" to (s.metrics[MetricKey.FREQUENCY]?.let { "${Format.number(it, 1)} Hz" } ?: "None clear"),
        )
    }
}

private fun setup(s: MeasurementSession): List<Pair<String, String>> = listOfNotNull(
    if (s.type == InstrumentType.SOUND) "Scale" to Format.scaleLabel(scaleOf(s)) else null,
    s.configuration["exposure_profile"]?.let { "Profile" to it },
    s.configuration["frequency_weighting"]?.let { "Weighting" to it },
    s.configuration["window_ms"]?.let { "Window" to "$it ms" },
    s.metrics[MetricKey.SAMPLING]?.let { "Sampling" to "${Format.number(it, 0)} Hz" },
    "Sensor" to s.sensorInfo,
)
