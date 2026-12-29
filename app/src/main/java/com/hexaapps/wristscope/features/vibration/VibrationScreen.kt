package com.hexaapps.wristscope.features.vibration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hexaapps.wristscope.core.design.BodyText
import com.hexaapps.wristscope.core.design.Dial
import com.hexaapps.wristscope.core.design.DialStyle
import com.hexaapps.wristscope.core.design.DialZone
import com.hexaapps.wristscope.core.design.DigitalHeader
import com.hexaapps.wristscope.core.design.FaceLabel
import com.hexaapps.wristscope.core.design.FaceSlot
import com.hexaapps.wristscope.core.design.FaceStat
import com.hexaapps.wristscope.core.design.LineChart
import com.hexaapps.wristscope.core.design.LocalInstrumentColors
import com.hexaapps.wristscope.core.design.NeedleStyle
import com.hexaapps.wristscope.core.design.SectionLabel
import com.hexaapps.wristscope.core.design.SpectrumBars
import com.hexaapps.wristscope.core.design.StatRow
import com.hexaapps.wristscope.core.design.Waveform
import com.hexaapps.wristscope.core.design.faceText
import com.hexaapps.wristscope.core.design.statusLabel
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.GaugeScale
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.MotionContext
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.VibrationReading
import com.hexaapps.wristscope.features.instrument.InstrumentActions
import com.hexaapps.wristscope.features.instrument.InstrumentScaffold

@Composable
fun VibrationScreen(state: MonitorState<VibrationReading>, settings: AppSettings, actions: InstrumentActions) {
    val reading = state.reading
    val unit = settings.accelerationUnit
    val live = reading.rms != null
    fun shown(value: Double?) = "${Format.acceleration(value, unit)} ${unit.label}"
    InstrumentScaffold(
        InstrumentType.VIBRATION, state, settings.appearance, actions,
        analog = { VibrationAnalogFace(state, settings, it) },
        digital = { VibrationDigitalFace(state, settings, it) },
    ) {
        item { SectionLabel("Session ${Format.duration(state.elapsedMs)}") }
        item { StatRow("Now", shown(reading.magnitude)) }
        item { StatRow("Window peak", shown(reading.windowPeak)) }
        item { StatRow("Highest peak", shown(reading.sessionPeak)) }
        item { StatRow("Highest RMS", shown(reading.maximumRms)) }
        item { StatRow("Session RMS", shown(reading.sessionRms)) }
        item { SectionLabel("Axes, gravity removed") }
        item { StatRow("X", shown(reading.x.takeIf { live })) }
        item { StatRow("Y", shown(reading.y.takeIf { live })) }
        item { StatRow("Z", shown(reading.z.takeIf { live })) }
        item { SectionLabel("RMS history") }
        item {
            LineChart(
                state.history.map { (it.average * unit.perMps2).toFloat() }, LocalInstrumentColors.current.accent,
                "Vibration history", Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
                minimumSpan = (0.5 * unit.perMps2).toFloat(), zeroBased = true,
            )
        }
        if (settings.frequencyAnalysis) {
            item { SectionLabel("Spectrum") }
            item {
                SpectrumBars(
                    reading.spectrum?.magnitudes.orEmpty(), LocalInstrumentColors.current.secondary,
                    Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp),
                )
            }
            item { StatRow("Range", reading.spectrum?.let { "0 to ${Format.number(it.maxFrequencyHz, 0)} Hz" } ?: Format.NONE) }
            item { StatRow("Dominant", reading.spectrum?.dominantHz?.let { "${Format.number(it, 1)} Hz" } ?: "None clear") }
            item { StatRow("Tonal share", reading.spectrum?.let { "${Format.number(it.confidence * 100, 0)}%" } ?: Format.NONE) }
        }
        item { SectionLabel("Sensor") }
        item { StatRow("Sampling", reading.samplingHz?.let { "${Format.number(it, 0)} Hz" } ?: Format.NONE) }
        item { StatRow("Motion type", contextLabel(reading.context)) }
        if (!reading.gyroscopeAvailable && state.status == SensorStatus.MEASURING) {
            item { BodyText("No gyroscope, so arm movement is harder to tell from vibration.") }
        }
        item { BodyText("Measured at your wrist, which damps and adds movement. Haptics stay off while measuring.") }
    }
}

private fun contextLabel(context: MotionContext) = when (context) {
    MotionContext.UNKNOWN -> "Unclear"
    MotionContext.STILL -> "Still"
    MotionContext.WRIST_MOVEMENT -> "Wrist movement"
    MotionContext.VIBRATION -> "Vibration"
}

private fun contextTag(state: MonitorState<VibrationReading>) =
    if (state.status != SensorStatus.MEASURING) statusLabel(state.status, state.phase).uppercase()
    else when (state.reading.context) {
        MotionContext.UNKNOWN -> "MIXED MOTION"
        MotionContext.STILL -> "STILL"
        MotionContext.WRIST_MOVEMENT -> "WRIST MOVING"
        MotionContext.VIBRATION -> "VIBRATION"
    }

@Composable
fun vibrationDialStyle() = DialStyle(
    startAngle = 180f, sweep = 180f, needle = NeedleStyle.FINE,
    tickColor = LocalInstrumentColors.current.ivory, needleColor = LocalInstrumentColors.current.accent,
    labelSize = 0.066f,
)

@Composable
private fun BoxScope.VibrationAnalogFace(state: MonitorState<VibrationReading>, settings: AppSettings, unit: Dp) {
    val colors = LocalInstrumentColors.current
    val accUnit = settings.accelerationUnit
    val factor = accUnit.perMps2
    val scale = GaugeScale.vibration(settings.vibrationSensitivity, accUnit)
    val reading = state.reading
    val number = Format.acceleration(reading.rms, accUnit)
    val zones = if (settings.vibrationAlertMps2 > 0) {
        listOf(DialZone(settings.vibrationAlertMps2 * factor, scale.max, colors.critical))
    } else emptyList()
    Dial(
        scale, reading.rms?.times(factor), vibrationDialStyle(), "Vibration $number ${accUnit.label} RMS",
        Modifier.fillMaxSize(), zones, marker = reading.sessionPeak?.times(factor),
    )
    FaceSlot(unit, 66f) { FaceLabel(contextTag(state), faceText(unit * 8.5f, colors.muted)) }
    FaceSlot(unit, 117f) {
        FaceLabel(number, faceText(unit * 27f, if (state.alertActive) colors.critical else colors.text, FontWeight.SemiBold))
    }
    FaceSlot(unit, 135f) { FaceLabel("${accUnit.label} RMS", faceText(unit * 9.5f, colors.muted)) }
    FaceSlot(unit, 121f, centerX = 34f) { FaceStat("PEAK", Format.acceleration(reading.sessionPeak, accUnit), unit) }
    FaceSlot(unit, 121f, centerX = 158f) {
        FaceStat("FREQ", reading.spectrum?.dominantHz?.let { "${Format.number(it, 1)} Hz" } ?: Format.NONE, unit)
    }
}

@Composable
private fun BoxScope.VibrationDigitalFace(state: MonitorState<VibrationReading>, settings: AppSettings, unit: Dp) {
    val colors = LocalInstrumentColors.current
    val accUnit = settings.accelerationUnit
    val reading = state.reading
    FaceSlot(unit, 21f) { DigitalHeader("VIBRATION", state, unit) }
    FaceSlot(unit, 53f) {
        FaceLabel(
            Format.acceleration(reading.rms, accUnit),
            faceText(unit * 48f, if (state.alertActive) colors.critical else colors.text),
        )
    }
    FaceSlot(unit, 82f) { FaceLabel("${accUnit.label} RMS", faceText(unit * 12f, colors.accent)) }
    FaceSlot(unit, 104f) { Waveform(reading.waveform, colors.accent, Modifier.width(unit * 150).height(unit * 28)) }
    FaceSlot(unit, 132f) {
        Row(Modifier.width(unit * 162), Arrangement.SpaceBetween) {
            FaceStat("PEAK", Format.acceleration(reading.sessionPeak, accUnit), unit)
            FaceStat("FREQ", reading.spectrum?.dominantHz?.let { "${Format.number(it, 1)} Hz" } ?: Format.NONE, unit)
            FaceStat("RATE", reading.samplingHz?.let { "${Format.number(it, 0)} Hz" } ?: Format.NONE, unit)
        }
    }
}
