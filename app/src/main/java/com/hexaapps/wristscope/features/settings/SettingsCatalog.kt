package com.hexaapps.wristscope.features.settings

import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.models.AccelerationUnit
import com.hexaapps.wristscope.domain.models.AccentTheme
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.AppearanceMode
import com.hexaapps.wristscope.domain.models.BatteryMode
import com.hexaapps.wristscope.domain.models.ExposureProfile
import com.hexaapps.wristscope.domain.models.FrequencyWeighting
import com.hexaapps.wristscope.domain.models.RefreshRate
import com.hexaapps.wristscope.domain.models.SpeedRange
import com.hexaapps.wristscope.domain.models.SpeedSmoothing
import com.hexaapps.wristscope.domain.models.SpeedUnit
import com.hexaapps.wristscope.domain.models.TimeWeighting
import com.hexaapps.wristscope.domain.models.UncalibratedDisplay
import com.hexaapps.wristscope.domain.models.VibrationSensitivity

enum class SettingsSection(val title: String) {
    GENERAL("General"),
    NOISE("Noise"),
    SPEED("Speed"),
    VIBRATION("Vibration"),
    BATTERY("Battery"),
}

sealed interface SettingItem {
    val label: String

    class Toggle(
        override val label: String,
        val get: (AppSettings) -> Boolean,
        val set: (AppSettings, Boolean) -> AppSettings,
    ) : SettingItem

    /** Pick one of a fixed list, shown on its own page. */
    class Choice<T>(
        override val label: String,
        val options: List<T>,
        val text: (T) -> String,
        val get: (AppSettings) -> T,
        val set: (AppSettings, T) -> AppSettings,
        val detail: ((T) -> String)? = null,
    ) : SettingItem {
        fun currentText(settings: AppSettings) = text(get(settings))
        fun optionTexts() = options.map(text)
        fun optionDetails() = options.map { detail?.invoke(it) }
        fun selectedIndex(settings: AppSettings) = options.indexOf(get(settings))
        fun select(settings: AppSettings, index: Int) = set(settings, options[index])
    }
}

/** Declarative list of settings. Every entry here changes real behaviour. */
object SettingsCatalog {
    fun items(section: SettingsSection): List<SettingItem> = when (section) {
        SettingsSection.GENERAL -> general
        SettingsSection.NOISE -> noise
        SettingsSection.SPEED -> speed
        SettingsSection.VIBRATION -> vibration
        SettingsSection.BATTERY -> battery
    }

    private val general = listOf(
        SettingItem.Choice(
            "Appearance", AppearanceMode.entries, { if (it == AppearanceMode.ANALOG) "Analog" else "Digital" },
            { it.appearance }, { s, v -> s.copy(appearance = v) },
        ),
        SettingItem.Choice("Accent", AccentTheme.entries, { it.label }, { it.accent }, { s, v -> s.copy(accent = v) }),
        SettingItem.Choice(
            "Screen updates", RefreshRate.entries, { it.label }, { it.refreshRate }, { s, v -> s.copy(refreshRate = v) },
        ),
        SettingItem.Toggle("Keep screen on", { it.keepScreenOn }, { s, v -> s.copy(keepScreenOn = v) }),
        SettingItem.Toggle("Haptic feedback", { it.haptics }, { s, v -> s.copy(haptics = v) }),
        SettingItem.Toggle("Notifications", { it.notifications }, { s, v -> s.copy(notifications = v) }),
    )

    private fun custom(settings: AppSettings, change: (ExposureProfile) -> ExposureProfile) =
        settings.copy(exposure = change(settings.exposure).copy(name = ExposureProfile.CUSTOM))

    private val noise = listOf(
        SettingItem.Choice(
            "Exposure profile", ExposureProfile.presets.map { it.name }, { it }, { it.exposure.name },
            { s, name -> s.copy(exposure = ExposureProfile.presets.first { it.name == name }) },
            detail = { name -> Format.profile(ExposureProfile.presets.first { it.name == name }) },
        ),
        SettingItem.Choice(
            "Warning level", (60..110 step 5).toList(), { "$it dB" }, { it.soundAlertDb }, { s, v -> s.copy(soundAlertDb = v) },
        ),
        SettingItem.Choice(
            "Uncalibrated scale", UncalibratedDisplay.entries, { it.label }, { it.uncalibratedDisplay },
            { s, v -> s.copy(uncalibratedDisplay = v) },
        ),
        SettingItem.Choice(
            "Weighting", FrequencyWeighting.entries, { "${it.symbol} weighting" }, { it.exposure.frequencyWeighting },
            { s, v -> custom(s) { it.copy(frequencyWeighting = v) } },
        ),
        SettingItem.Choice(
            "Response", TimeWeighting.entries, { it.label }, { it.exposure.timeWeighting },
            { s, v -> custom(s) { it.copy(timeWeighting = v) } },
        ),
        SettingItem.Choice(
            "Criterion level", listOf(80.0, 82.0, 85.0, 87.0, 90.0), { "${it.toInt()} dB" }, { it.exposure.criterionDb },
            { s, v -> custom(s) { it.copy(criterionDb = v) } },
        ),
        SettingItem.Choice(
            "Exchange rate", listOf(3.0, 4.0, 5.0), { "${it.toInt()} dB" }, { it.exposure.exchangeRateDb },
            { s, v -> custom(s) { it.copy(exchangeRateDb = v) } },
        ),
        SettingItem.Choice(
            "Criterion time", listOf(4.0, 8.0, 12.0, 24.0), { "${it.toInt()} h" }, { it.exposure.durationHours },
            { s, v -> custom(s) { it.copy(durationHours = v) } },
        ),
        SettingItem.Choice(
            "Dose threshold", listOf(0.0, 70.0, 75.0, 80.0, 85.0, 90.0), { if (it == 0.0) "None" else "${it.toInt()} dB" },
            { it.exposure.thresholdDb }, { s, v -> custom(s) { it.copy(thresholdDb = v) } },
        ),
    )

    private val speed = listOf(
        SettingItem.Choice("Units", SpeedUnit.entries, { it.label }, { it.speedUnit }, { s, v -> s.copy(speedUnit = v) }),
        SettingItem.Choice(
            "Dial range", SpeedRange.entries, { "${it.label}, ${it.maxKmh} km/h" }, { it.speedRange },
            { s, v -> s.copy(speedRange = v) },
        ),
        SettingItem.Choice(
            "GPS updates", listOf(1, 2, 5), { "Every $it s" }, { it.gpsIntervalSeconds },
            { s, v -> s.copy(gpsIntervalSeconds = v) },
        ),
        SettingItem.Choice(
            "Smoothing", SpeedSmoothing.entries, { it.label }, { it.speedSmoothing }, { s, v -> s.copy(speedSmoothing = v) },
        ),
        SettingItem.Choice(
            "Speed alert", listOf(0, 10, 20, 30, 40, 50, 60, 80, 100, 120), { if (it == 0) "Off" else "$it km/h" },
            { it.speedAlertKmh }, { s, v -> s.copy(speedAlertKmh = v) },
        ),
        SettingItem.Toggle("Show accuracy", { it.showGpsAccuracy }, { s, v -> s.copy(showGpsAccuracy = v) }),
    )

    private val vibration = listOf(
        SettingItem.Choice(
            "Units", AccelerationUnit.entries, { it.label }, { it.accelerationUnit }, { s, v -> s.copy(accelerationUnit = v) },
        ),
        SettingItem.Choice(
            "RMS window", listOf(500, 1000, 2000, 5000), { "${Format.number(it / 1000.0, 1)} s" }, { it.vibrationWindowMs },
            { s, v -> s.copy(vibrationWindowMs = v) },
        ),
        SettingItem.Choice(
            "Sensitivity", VibrationSensitivity.entries, { "${it.label}, 0 to ${it.fullScaleMps2.toInt()} m/s²" },
            { it.vibrationSensitivity }, { s, v -> s.copy(vibrationSensitivity = v) },
        ),
        SettingItem.Choice(
            "RMS alert", listOf(0, 1, 2, 5, 10, 20), { if (it == 0) "Off" else "$it m/s²" }, { it.vibrationAlertMps2 },
            { s, v -> s.copy(vibrationAlertMps2 = v) },
        ),
        SettingItem.Toggle("Noise filter", { it.noiseFilter }, { s, v -> s.copy(noiseFilter = v) }),
        SettingItem.Toggle("Frequency analysis", { it.frequencyAnalysis }, { s, v -> s.copy(frequencyAnalysis = v) }),
    )

    private val battery = listOf(
        SettingItem.Choice(
            "Mode", BatteryMode.entries, { it.label }, { it.batteryMode }, { s, v -> s.copy(batteryMode = v) },
            detail = {
                "Motion up to ${1_000_000 / it.motionPeriodUs} Hz" + if (it.locationFactor > 1) ", GPS half as often" else ""
            },
        ),
    )
}
