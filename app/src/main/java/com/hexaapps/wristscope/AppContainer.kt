package com.hexaapps.wristscope

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.hexaapps.wristscope.core.utilities.DisplayState
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.core.utilities.Haptics
import com.hexaapps.wristscope.core.utilities.SystemClockSource
import com.hexaapps.wristscope.data.database.WristScopeDatabase
import com.hexaapps.wristscope.data.preferences.SettingsRepository
import com.hexaapps.wristscope.data.repositories.ExportRepository
import com.hexaapps.wristscope.data.repositories.SessionRepository
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.features.tile.InstrumentTileService
import com.hexaapps.wristscope.sensors.audio.AudioSource
import com.hexaapps.wristscope.sensors.audio.MicrophoneSource
import com.hexaapps.wristscope.sensors.location.DeviceLocationSource
import com.hexaapps.wristscope.sensors.location.LocationSource
import com.hexaapps.wristscope.sensors.motion.DeviceMotionSource
import com.hexaapps.wristscope.sensors.motion.MotionSource
import com.hexaapps.wristscope.services.monitoring.InstrumentMonitor
import com.hexaapps.wristscope.services.monitoring.MonitorEnvironment
import com.hexaapps.wristscope.services.monitoring.MonitoringService
import com.hexaapps.wristscope.services.monitoring.SoundMonitor
import com.hexaapps.wristscope.services.monitoring.SpeedMonitor
import com.hexaapps.wristscope.services.monitoring.VibrationMonitor
import com.hexaapps.wristscope.services.notifications.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Hand-written dependency graph. The app is small enough that a DI framework would only add weight. */
class AppContainer(
    private val context: Context,
    val audioSource: AudioSource = MicrophoneSource(context),
    locationSource: LocationSource = DeviceLocationSource(context),
    val motionSource: MotionSource = DeviceMotionSource(context),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val database = Room.databaseBuilder(context, WristScopeDatabase::class.java, "wristscope.db").build()

    val settings = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
            context.preferencesDataStoreFile("settings")
        },
        scope,
    )
    val sessions = SessionRepository(database.sessions())
    val exports = ExportRepository(context, sessions)
    val display = DisplayState()
    val notifier = Notifier(context)
    val haptics = Haptics(context) { settings.loaded.value?.haptics == true && !vibration.isMeasuring }

    private val environment = MonitorEnvironment(
        scope, Dispatchers.Default, settings, sessions, display, SystemClockSource, ::raiseAlert,
    )
    val sound = SoundMonitor(environment, audioSource)
    val speed = SpeedMonitor(environment, locationSource)
    val vibration: VibrationMonitor = VibrationMonitor(environment, motionSource)
    val monitors: List<InstrumentMonitor<*>> = listOf(sound, speed, vibration)

    init {
        monitors.forEach { monitor ->
            scope.launch { monitor.completed.collect { onSessionCompleted(it) } }
        }
    }

    fun monitor(type: InstrumentType): InstrumentMonitor<*> = when (type) {
        InstrumentType.SOUND -> sound
        InstrumentType.SPEED -> speed
        InstrumentType.VIBRATION -> vibration
    }

    fun startSession(type: InstrumentType) = MonitoringService.start(context, type)

    private fun raiseAlert(type: InstrumentType, text: String) {
        haptics.alert()
        // On screen the instrument itself shows the alert. A notification would also buzz the
        // motor, which must stay still while vibration is being measured.
        if (settings.loaded.value?.notifications == true && !display.interactive.value) {
            notifier.alert(type, text, silent = vibration.isMeasuring)
        }
    }

    private suspend fun onSessionCompleted(id: Long) {
        InstrumentTileService.requestUpdate(context)
        val current = settings.current()
        if (!current.notifications || display.interactive.value) return
        val session = sessions.session(id).first() ?: return
        notifier.finished(session.type, Format.headline(session, current.speedUnit, current.accelerationUnit))
    }
}
