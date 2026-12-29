package com.hexaapps.wristscope.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.ExposureProfile
import com.hexaapps.wristscope.domain.models.MotionCalibration
import com.hexaapps.wristscope.domain.models.SoundCalibration
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class SettingsRepository(private val store: DataStore<Preferences>, scope: CoroutineScope) {
    private val stored: Flow<AppSettings> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toSettings() }

    /** Null until the first read finishes, so the UI never flashes the default appearance. */
    val loaded: StateFlow<AppSettings?> = stored.map<AppSettings, AppSettings?> { it }
        .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun current(): AppSettings = stored.first()

    suspend fun update(change: (AppSettings) -> AppSettings) {
        store.edit { preferences -> preferences.write(change(preferences.toSettings())) }
    }

    private object Keys {
        val appearance = stringPreferencesKey("appearance")
        val accent = stringPreferencesKey("accent")
        val haptics = booleanPreferencesKey("haptics")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val refreshRate = stringPreferencesKey("refresh_rate")
        val batteryMode = stringPreferencesKey("battery_mode")
        val notifications = booleanPreferencesKey("notifications")
        val soundOffset = doublePreferencesKey("sound_offset_db")
        val soundCalibratedAt = longPreferencesKey("sound_calibrated_at")
        val uncalibratedDisplay = stringPreferencesKey("uncalibrated_display")
        val profileName = stringPreferencesKey("exposure_name")
        val criterion = doublePreferencesKey("exposure_criterion")
        val exchangeRate = doublePreferencesKey("exposure_exchange_rate")
        val duration = doublePreferencesKey("exposure_duration_hours")
        val threshold = doublePreferencesKey("exposure_threshold")
        val frequencyWeighting = stringPreferencesKey("frequency_weighting")
        val timeWeighting = stringPreferencesKey("time_weighting")
        val soundAlert = intPreferencesKey("sound_alert_db")
        val speedUnit = stringPreferencesKey("speed_unit")
        val gpsInterval = intPreferencesKey("gps_interval_s")
        val speedSmoothing = stringPreferencesKey("speed_smoothing")
        val showGpsAccuracy = booleanPreferencesKey("show_gps_accuracy")
        val speedRange = stringPreferencesKey("speed_range")
        val speedAlert = intPreferencesKey("speed_alert_kmh")
        val accelerationUnit = stringPreferencesKey("acceleration_unit")
        val vibrationWindow = intPreferencesKey("vibration_window_ms")
        val sensitivity = stringPreferencesKey("vibration_sensitivity")
        val vibrationAlert = intPreferencesKey("vibration_alert_mps2")
        val noiseFilter = booleanPreferencesKey("noise_filter")
        val frequencyAnalysis = booleanPreferencesKey("frequency_analysis")
        val motionFloor = doublePreferencesKey("motion_noise_floor")
        val motionGravity = doublePreferencesKey("motion_gravity_mean")
        val motionCalibratedAt = longPreferencesKey("motion_calibrated_at")
    }

    private inline fun <reified T : Enum<T>> Preferences.enum(key: Preferences.Key<String>, default: T): T =
        enumValues<T>().firstOrNull { it.name == this[key] } ?: default

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        val soundOffset = this[Keys.soundOffset]
        val motionFloor = this[Keys.motionFloor]
        return AppSettings(
            appearance = enum(Keys.appearance, d.appearance),
            accent = enum(Keys.accent, d.accent),
            haptics = this[Keys.haptics] ?: d.haptics,
            keepScreenOn = this[Keys.keepScreenOn] ?: d.keepScreenOn,
            refreshRate = enum(Keys.refreshRate, d.refreshRate),
            batteryMode = enum(Keys.batteryMode, d.batteryMode),
            notifications = this[Keys.notifications] ?: d.notifications,
            soundCalibration = soundOffset?.let { SoundCalibration(it, this[Keys.soundCalibratedAt] ?: 0) },
            uncalibratedDisplay = enum(Keys.uncalibratedDisplay, d.uncalibratedDisplay),
            exposure = ExposureProfile(
                name = this[Keys.profileName] ?: d.exposure.name,
                criterionDb = this[Keys.criterion] ?: d.exposure.criterionDb,
                exchangeRateDb = this[Keys.exchangeRate] ?: d.exposure.exchangeRateDb,
                durationHours = this[Keys.duration] ?: d.exposure.durationHours,
                thresholdDb = this[Keys.threshold] ?: d.exposure.thresholdDb,
                frequencyWeighting = enum(Keys.frequencyWeighting, d.exposure.frequencyWeighting),
                timeWeighting = enum(Keys.timeWeighting, d.exposure.timeWeighting),
            ),
            soundAlertDb = this[Keys.soundAlert] ?: d.soundAlertDb,
            speedUnit = enum(Keys.speedUnit, d.speedUnit),
            gpsIntervalSeconds = this[Keys.gpsInterval] ?: d.gpsIntervalSeconds,
            speedSmoothing = enum(Keys.speedSmoothing, d.speedSmoothing),
            showGpsAccuracy = this[Keys.showGpsAccuracy] ?: d.showGpsAccuracy,
            speedRange = enum(Keys.speedRange, d.speedRange),
            speedAlertKmh = this[Keys.speedAlert] ?: d.speedAlertKmh,
            accelerationUnit = enum(Keys.accelerationUnit, d.accelerationUnit),
            vibrationWindowMs = this[Keys.vibrationWindow] ?: d.vibrationWindowMs,
            vibrationSensitivity = enum(Keys.sensitivity, d.vibrationSensitivity),
            vibrationAlertMps2 = this[Keys.vibrationAlert] ?: d.vibrationAlertMps2,
            noiseFilter = this[Keys.noiseFilter] ?: d.noiseFilter,
            frequencyAnalysis = this[Keys.frequencyAnalysis] ?: d.frequencyAnalysis,
            motionCalibration = motionFloor?.let {
                MotionCalibration(it, this[Keys.motionGravity] ?: 0.0, this[Keys.motionCalibratedAt] ?: 0)
            },
        )
    }

    private fun MutablePreferences.write(s: AppSettings) {
        this[Keys.appearance] = s.appearance.name
        this[Keys.accent] = s.accent.name
        this[Keys.haptics] = s.haptics
        this[Keys.keepScreenOn] = s.keepScreenOn
        this[Keys.refreshRate] = s.refreshRate.name
        this[Keys.batteryMode] = s.batteryMode.name
        this[Keys.notifications] = s.notifications
        put(Keys.soundOffset, s.soundCalibration?.offsetDb)
        put(Keys.soundCalibratedAt, s.soundCalibration?.calibratedAtMs)
        this[Keys.uncalibratedDisplay] = s.uncalibratedDisplay.name
        this[Keys.profileName] = s.exposure.name
        this[Keys.criterion] = s.exposure.criterionDb
        this[Keys.exchangeRate] = s.exposure.exchangeRateDb
        this[Keys.duration] = s.exposure.durationHours
        this[Keys.threshold] = s.exposure.thresholdDb
        this[Keys.frequencyWeighting] = s.exposure.frequencyWeighting.name
        this[Keys.timeWeighting] = s.exposure.timeWeighting.name
        this[Keys.soundAlert] = s.soundAlertDb
        this[Keys.speedUnit] = s.speedUnit.name
        this[Keys.gpsInterval] = s.gpsIntervalSeconds
        this[Keys.speedSmoothing] = s.speedSmoothing.name
        this[Keys.showGpsAccuracy] = s.showGpsAccuracy
        this[Keys.speedRange] = s.speedRange.name
        this[Keys.speedAlert] = s.speedAlertKmh
        this[Keys.accelerationUnit] = s.accelerationUnit.name
        this[Keys.vibrationWindow] = s.vibrationWindowMs
        this[Keys.sensitivity] = s.vibrationSensitivity.name
        this[Keys.vibrationAlert] = s.vibrationAlertMps2
        this[Keys.noiseFilter] = s.noiseFilter
        this[Keys.frequencyAnalysis] = s.frequencyAnalysis
        put(Keys.motionFloor, s.motionCalibration?.noiseFloorRms)
        put(Keys.motionGravity, s.motionCalibration?.gravityMean)
        put(Keys.motionCalibratedAt, s.motionCalibration?.calibratedAtMs)
    }

    private fun <T : Any> MutablePreferences.put(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else this[key] = value
    }
}
