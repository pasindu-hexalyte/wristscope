package com.hexaapps.wristscope.features.noise

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.hexaapps.wristscope.core.design.ProgressLine
import com.hexaapps.wristscope.core.design.SectionLabel
import com.hexaapps.wristscope.core.design.StatRow
import com.hexaapps.wristscope.core.design.faceText
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.GaugeScale
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.domain.models.SoundReading
import com.hexaapps.wristscope.domain.models.SoundScale
import com.hexaapps.wristscope.features.instrument.InstrumentActions
import com.hexaapps.wristscope.features.instrument.InstrumentScaffold
import com.hexaapps.wristscope.services.monitoring.soundScale

/** While idle the face previews the scale the next session will use. */
private fun MonitorState<SoundReading>.displayed(settings: AppSettings): SoundReading =
    if (phase != SessionPhase.IDLE) reading
    else SoundReading(weighting = settings.exposure.frequencyWeighting, scale = settings.soundScale())

@Composable
fun SoundScreen(state: MonitorState<SoundReading>, settings: AppSettings, actions: InstrumentActions) {
    val reading = state.displayed(settings)
    val levelName = "L${reading.weighting.symbol}eq"
    InstrumentScaffold(
        InstrumentType.SOUND, state, settings.appearance, actions,
        analog = { unit -> SoundAnalogFace(state, reading, settings, unit) },
        digital = { unit -> SoundDigitalFace(state, reading, settings, unit) },
    ) {
        item { SectionLabel("Session ${Format.duration(state.elapsedMs)}") }
        item { StatRow("Average $levelName", Format.level(reading.equivalent, reading.scale)) }
        item { StatRow("Maximum", Format.level(reading.maximum, reading.scale)) }
        item { StatRow("Minimum", Format.level(reading.minimum, reading.scale)) }
        item { StatRow("Peak (C)", Format.level(reading.peak, reading.scale)) }
        item { SectionLabel("Level history") }
        item {
            LineChart(
                state.history.map { it.average }, LocalInstrumentColors.current.accent, "Sound level history",
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp), minimumSpan = 10f,
                threshold = settings.soundAlertDb.toFloat().takeIf { reading.scale != SoundScale.DBFS },
            )
        }
        item { SectionLabel("Noise dose, estimate") }
        if (reading.scale == SoundScale.DBFS) {
            item { BodyText("Dose needs an absolute level. Calibrate, or show estimated dB.") }
        } else {
            item { ExposureProgress(reading.dosePercent) }
            item { StatRow("TWA ${Format.number(settings.exposure.durationHours, 0)} h", Format.level(reading.twa, reading.scale)) }
            item { StatRow("Profile", settings.exposure.name) }
        }
        item { BodyText(scaleNote(reading.scale)) }
    }
}

private fun scaleNote(scale: SoundScale) = when (scale) {
    SoundScale.CALIBRATED -> "Calibrated by you against a reference meter. Not a certified instrument."
    SoundScale.ESTIMATED -> "Uncalibrated. Assumes a typical Android microphone and can be off by 10 dB or more."
    SoundScale.DBFS -> "Uncalibrated. dBFS is relative to the microphone's digital maximum, not a sound pressure level."
}

@Composable
private fun ExposureProgress(dose: Double?) {
    val colors = LocalInstrumentColors.current
    val color = when {
        (dose ?: 0.0) >= 100 -> colors.critical
        (dose ?: 0.0) >= 50 -> colors.warning
        else -> colors.normal
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.spacedBy(4.dp)) {
        StatRow("Of daily limit", Format.dose(dose), valueColor = color)
        ProgressLine(((dose ?: 0.0) / 100).toFloat(), color)
    }
}

@Composable
fun soundZones(scale: SoundScale, alertDb: Int): List<DialZone> {
    // Without an absolute reference there is no level that can honestly be called loud.
    if (scale == SoundScale.DBFS) return emptyList()
    val colors = LocalInstrumentColors.current
    val red = alertDb.toDouble()
    return listOf(
        DialZone(20.0, red - 10, colors.normal),
        DialZone(red - 10, red, colors.warning),
        DialZone(red, 120.0, colors.critical),
    )
}

@Composable
fun soundDialStyle() = DialStyle(
    startAngle = 150f, sweep = 240f, needle = NeedleStyle.FULL,
    tickColor = LocalInstrumentColors.current.text, needleColor = LocalInstrumentColors.current.accent,
)

@Composable
private fun levelColor(state: MonitorState<*>): Color =
    if (state.alertActive) LocalInstrumentColors.current.critical else LocalInstrumentColors.current.text

private fun shortScale(scale: SoundScale) = when (scale) {
    SoundScale.CALIBRATED -> "CAL"
    SoundScale.ESTIMATED -> "UNCAL EST"
    SoundScale.DBFS -> "UNCAL"
}

@Composable
private fun BoxScope.SoundAnalogFace(state: MonitorState<SoundReading>, reading: SoundReading, settings: AppSettings, unit: Dp) {
    val colors = LocalInstrumentColors.current
    val number = Format.level(reading.level, reading.scale)
    Dial(
        GaugeScale.sound(reading.scale), reading.level, soundDialStyle(),
        "Sound level $number ${Format.levelUnit(reading)}",
        Modifier.fillMaxSize(), soundZones(reading.scale, settings.soundAlertDb), marker = reading.maximum,
    )
    FaceSlot(unit, 118f) { FaceLabel(number, faceText(unit * 27f, levelColor(state), FontWeight.SemiBold)) }
    // Kept clear of the needle, because whether a reading is calibrated must always be legible.
    FaceSlot(unit, 135f) {
        Row(horizontalArrangement = Arrangement.spacedBy(unit * 4), verticalAlignment = Alignment.CenterVertically) {
            FaceLabel(Format.levelUnit(reading), faceText(unit * 9.5f, colors.muted))
            FaceLabel(
                shortScale(reading.scale),
                faceText(unit * 8.5f, if (reading.scale == SoundScale.CALIBRATED) colors.normal else colors.warning),
            )
        }
    }
}

@Composable
private fun BoxScope.SoundDigitalFace(state: MonitorState<SoundReading>, reading: SoundReading, settings: AppSettings, unit: Dp) {
    val colors = LocalInstrumentColors.current
    FaceSlot(unit, 21f) { DigitalHeader("SOUND", state, unit) }
    FaceSlot(unit, 57f) { FaceLabel(Format.level(reading.level, reading.scale), faceText(unit * 56f, levelColor(state), FontWeight.Medium)) }
    FaceSlot(unit, 89f) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FaceLabel(Format.levelUnit(reading), faceText(unit * 12f, colors.accent))
        }
    }
    FaceSlot(unit, 107f) {
        LineChart(
            state.history.takeLast(60).map { it.average }, colors.accent, "Recent sound level",
            Modifier.width(unit * 130).height(unit * 22), minimumSpan = 10f,
            threshold = settings.soundAlertDb.toFloat().takeIf { reading.scale != SoundScale.DBFS },
        )
    }
    FaceSlot(unit, 131f) {
        Row(Modifier.width(unit * 160), Arrangement.SpaceBetween) {
            FaceStat("AVG", Format.level(reading.equivalent, reading.scale), unit)
            FaceStat(shortScale(reading.scale), Format.duration(state.elapsedMs), unit)
            FaceStat("MAX", Format.level(reading.maximum, reading.scale), unit)
        }
    }
}
