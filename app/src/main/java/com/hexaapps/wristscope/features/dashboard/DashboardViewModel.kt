package com.hexaapps.wristscope.features.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.data.preferences.SettingsRepository
import com.hexaapps.wristscope.data.repositories.SessionRepository
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MeasurementSession
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.domain.models.SoundReading
import com.hexaapps.wristscope.domain.models.SoundScale
import com.hexaapps.wristscope.domain.models.SpeedReading
import com.hexaapps.wristscope.domain.models.VibrationReading
import com.hexaapps.wristscope.services.monitoring.SoundMonitor
import com.hexaapps.wristscope.services.monitoring.SpeedMonitor
import com.hexaapps.wristscope.services.monitoring.VibrationMonitor
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** One dashboard row. [gaugeValue] is in display units and null unless a session is live. */
data class ModuleState(
    val type: InstrumentType,
    val phase: SessionPhase = SessionPhase.IDLE,
    val status: SensorStatus = SensorStatus.READY,
    val value: String = "No sessions yet",
    val gaugeValue: Double? = null,
)

class DashboardViewModel(
    private val sound: SoundMonitor,
    private val speed: SpeedMonitor,
    private val vibration: VibrationMonitor,
    settings: SettingsRepository,
    sessions: SessionRepository,
) : ViewModel() {
    private val latest = sessions.sessions.map { list ->
        InstrumentType.entries.associateWith { type -> list.firstOrNull { it.type == type } }
    }

    val modules: StateFlow<List<ModuleState>> = combine(
        sound.state, speed.state, vibration.state, latest, settings.loaded.filterNotNull(),
    ) { soundState, speedState, vibrationState, last, s ->
        listOf(
            module(InstrumentType.SOUND, soundState, sound.isSensorAvailable, last, s, soundText(soundState.reading), soundState.reading.level),
            module(
                InstrumentType.SPEED, speedState, speed.isSensorAvailable, last, s,
                speedText(speedState.reading, s), speedState.reading.speedMps?.times(s.speedUnit.perMps),
            ),
            module(
                InstrumentType.VIBRATION, vibrationState, vibration.isSensorAvailable, last, s,
                vibrationText(vibrationState.reading, s), vibrationState.reading.rms?.times(s.accelerationUnit.perMps2),
            ),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InstrumentType.entries.map { ModuleState(it) })

    private fun module(
        type: InstrumentType, state: MonitorState<*>, available: Boolean,
        last: Map<InstrumentType, MeasurementSession?>, settings: AppSettings, live: String, gauge: Double?,
    ) = ModuleState(
        type = type,
        phase = state.phase,
        status = if (available) state.status else SensorStatus.UNAVAILABLE,
        value = when {
            !available -> "Not on this watch"
            state.phase != SessionPhase.IDLE -> live
            else -> last[type]?.let { Format.headline(it, settings.speedUnit, settings.accelerationUnit) } ?: "No sessions yet"
        },
        gaugeValue = gauge.takeIf { state.phase != SessionPhase.IDLE },
    )

    private fun soundText(r: SoundReading) =
        "${if (r.scale == SoundScale.ESTIMATED) "≈" else ""}${Format.level(r.level, r.scale)} ${Format.levelUnit(r)}"

    private fun speedText(r: SpeedReading, s: AppSettings) = "${Format.speed(r.speedMps, s.speedUnit)} ${s.speedUnit.label}"

    private fun vibrationText(r: VibrationReading, s: AppSettings) =
        "${Format.acceleration(r.rms, s.accelerationUnit)} ${s.accelerationUnit.label}"
}
