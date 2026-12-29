package com.hexaapps.wristscope.features.speedometer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hexaapps.wristscope.core.design.BodyText
import com.hexaapps.wristscope.core.design.Dial
import com.hexaapps.wristscope.core.design.DialStyle
import com.hexaapps.wristscope.core.design.DigitalHeader
import com.hexaapps.wristscope.core.design.FaceLabel
import com.hexaapps.wristscope.core.design.FaceSlot
import com.hexaapps.wristscope.core.design.FaceStat
import com.hexaapps.wristscope.core.design.LineChart
import com.hexaapps.wristscope.core.design.LocalInstrumentColors
import com.hexaapps.wristscope.core.design.NeedleStyle
import com.hexaapps.wristscope.core.design.SectionLabel
import com.hexaapps.wristscope.core.design.StatRow
import com.hexaapps.wristscope.core.design.StatusDot
import com.hexaapps.wristscope.core.design.faceText
import com.hexaapps.wristscope.core.design.statusLabel
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.GaugeScale
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.domain.models.SpeedReading
import com.hexaapps.wristscope.domain.models.SpeedSource
import com.hexaapps.wristscope.features.instrument.InstrumentActions
import com.hexaapps.wristscope.features.instrument.InstrumentScaffold

@Composable
fun SpeedScreen(state: MonitorState<SpeedReading>, settings: AppSettings, actions: InstrumentActions) {
    val reading = state.reading
    val unit = settings.speedUnit
    InstrumentScaffold(
        InstrumentType.SPEED, state, settings.appearance, actions,
        analog = { SpeedAnalogFace(state, settings, it) },
        digital = { SpeedDigitalFace(state, settings, it) },
    ) {
        item { SectionLabel("Session ${Format.duration(state.elapsedMs)}") }
        item { StatRow("Maximum", "${Format.speed(reading.maximumMps, unit)} ${unit.label}") }
        item { StatRow("Average", "${Format.speed(reading.averageMps, unit)} ${unit.label}") }
        item { StatRow("Distance", Format.distance(reading.distanceM, unit)) }
        item { SectionLabel("Speed history") }
        item {
            LineChart(
                state.history.map { (it.average * unit.perMps).toFloat() }, LocalInstrumentColors.current.accent,
                "Speed history", Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
                minimumSpan = 5f, zeroBased = true,
            )
        }
        item { SectionLabel("Position fix") }
        item { StatRow("Status", statusLabel(state.status, state.phase)) }
        if (settings.showGpsAccuracy) {
            item { StatRow("Position", accuracy(reading)) }
            item {
                StatRow(
                    "Speed ±",
                    reading.speedAccuracyMps?.let { "${Format.speed(it, unit)} ${unit.label}" } ?: "Not reported",
                )
            }
        }
        item {
            StatRow(
                "Source",
                when (reading.source) {
                    SpeedSource.GNSS -> "Location fix"
                    SpeedSource.DERIVED -> "From positions"
                    null -> Format.NONE
                },
            )
        }
        item { BodyText("Satellite speed lags sudden changes and is unreliable indoors. Do not use it for driving decisions.") }
    }
}

private fun accuracy(reading: SpeedReading) =
    reading.horizontalAccuracyM?.let { "±${Format.number(it, 0)} m" } ?: Format.NONE

/** Short GPS line; a missing fix outranks accuracy. */
private fun fixLabel(state: MonitorState<SpeedReading>, showAccuracy: Boolean) = when {
    state.phase == SessionPhase.IDLE -> "GPS OFF"
    state.status == SensorStatus.MEASURING ->
        if (showAccuracy) "GPS ${accuracy(state.reading)}" else "GPS FIX"
    else -> "GPS ${statusLabel(state.status, state.phase).uppercase()}"
}

@Composable
fun speedDialStyle() = DialStyle(
    startAngle = 135f, sweep = 270f, needle = NeedleStyle.RIM,
    tickColor = LocalInstrumentColors.current.text, needleColor = LocalInstrumentColors.current.accent,
    labelSize = 0.07f, showTrail = true,
)

@Composable
private fun BoxScope.SpeedAnalogFace(state: MonitorState<SpeedReading>, settings: AppSettings, unit: Dp) {
    val colors = LocalInstrumentColors.current
    val factor = settings.speedUnit.perMps
    val number = Format.speed(state.reading.speedMps, settings.speedUnit)
    Dial(
        GaugeScale.speed(settings.speedRange, settings.speedUnit), state.reading.speedMps?.times(factor),
        speedDialStyle(), "Speed $number ${settings.speedUnit.label}", Modifier.fillMaxSize(),
        marker = state.reading.maximumMps?.times(factor),
    )
    FaceSlot(unit, 72f) { FaceLabel(settings.speedUnit.label, faceText(unit * 10f, colors.muted)) }
    FaceSlot(unit, 96f) {
        FaceLabel(number, faceText(unit * 34f, if (state.alertActive) colors.critical else colors.text, FontWeight.SemiBold))
    }
    FaceSlot(unit, 118f) {
        FaceLabel("MAX ${Format.speed(state.reading.maximumMps, settings.speedUnit)}", faceText(unit * 9.5f, colors.warning))
    }
    FaceSlot(unit, 131f) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(unit * 3)) {
            StatusDot(state.status, unit * 5)
            FaceLabel(fixLabel(state, settings.showGpsAccuracy), faceText(unit * 8.5f, colors.muted))
        }
    }
}

@Composable
private fun BoxScope.SpeedDigitalFace(state: MonitorState<SpeedReading>, settings: AppSettings, unit: Dp) {
    val colors = LocalInstrumentColors.current
    val speedUnit = settings.speedUnit
    FaceSlot(unit, 21f) { DigitalHeader("SPEED", state, unit) }
    FaceSlot(unit, 57f) {
        FaceLabel(
            Format.speed(state.reading.speedMps, speedUnit),
            faceText(unit * 56f, if (state.alertActive) colors.critical else colors.text),
        )
    }
    FaceSlot(unit, 89f) { FaceLabel(speedUnit.label, faceText(unit * 12f, colors.accent)) }
    FaceSlot(unit, 108f) { FaceLabel(
        "${fixLabel(state, settings.showGpsAccuracy)}   ${Format.duration(state.elapsedMs)}",
        faceText(unit * 10f, colors.muted),
    ) }
    FaceSlot(unit, 131f) {
        Row(Modifier.width(unit * 162), Arrangement.SpaceBetween) {
            FaceStat("AVG", Format.speed(state.reading.averageMps, speedUnit), unit)
            FaceStat("DIST", Format.distance(state.reading.distanceM, speedUnit), unit)
            FaceStat("MAX", Format.speed(state.reading.maximumMps, speedUnit), unit)
        }
    }
}
