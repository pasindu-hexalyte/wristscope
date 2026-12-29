package com.hexaapps.wristscope.domain.models

enum class AppearanceMode { ANALOG, DIGITAL }

enum class AccentTheme(val label: String) {
    CYAN("Electric cyan"),
    BLUE("Technical blue"),
    AMBER("Cockpit amber"),
    GREEN("Phosphor green"),
}

enum class SpeedUnit(val label: String, val perMps: Double) {
    KMH("km/h", 3.6),
    MPH("mph", 2.2369362920544),
    MPS("m/s", 1.0),
}

enum class AccelerationUnit(val label: String, val perMps2: Double) {
    MPS2("m/s²", 1.0),
    G("g", 1.0 / STANDARD_GRAVITY),
}

const val STANDARD_GRAVITY = 9.80665

enum class FrequencyWeighting(val symbol: String) { A("A"), C("C"), Z("Z") }

enum class TimeWeighting(val label: String, val seconds: Double) {
    FAST("Fast 125 ms", 0.125),
    SLOW("Slow 1 s", 1.0),
}

enum class UncalibratedDisplay(val label: String) {
    ESTIMATED("Estimated dB"),
    DBFS("Relative dBFS"),
}

/** Exposure rules. [thresholdDb] is the level below which no dose accumulates. */
data class ExposureProfile(
    val name: String,
    val criterionDb: Double,
    val exchangeRateDb: Double,
    val durationHours: Double,
    val thresholdDb: Double,
    val frequencyWeighting: FrequencyWeighting = FrequencyWeighting.A,
    val timeWeighting: TimeWeighting = TimeWeighting.SLOW,
) {
    companion object {
        const val CUSTOM = "Custom"
        val presets = listOf(
            ExposureProfile("NIOSH REL", 85.0, 3.0, 8.0, 80.0),
            ExposureProfile("OSHA PEL", 90.0, 5.0, 8.0, 90.0),
            ExposureProfile("OSHA action", 90.0, 5.0, 8.0, 80.0),
            ExposureProfile("EU upper", 85.0, 3.0, 8.0, 0.0),
        )
    }
}

enum class SpeedSmoothing(val label: String, val timeConstantSeconds: Double) {
    OFF("Off", 0.0),
    LIGHT("Light", 0.8),
    STRONG("Strong", 2.5),
}

enum class SpeedRange(val label: String, val maxKmh: Int) {
    WALK("Walk", 15),
    RUN("Run", 30),
    CYCLE("Cycle", 60),
    CITY("City", 120),
    ROAD("Road", 240),
}

enum class VibrationSensitivity(val label: String, val fullScaleMps2: Double) {
    HIGH("High", 5.0),
    NORMAL("Normal", 20.0),
    LOW("Low", 80.0),
}

enum class BatteryMode(
    val label: String,
    val uiIntervalMs: Long,
    val motionPeriodUs: Int,
    val locationFactor: Double,
) {
    PERFORMANCE("Performance", 100, 5_000, 1.0),
    BALANCED("Balanced", 200, 10_000, 1.0),
    POWER_SAVING("Power saving", 500, 20_000, 2.0),
}

enum class RefreshRate(val label: String, val factor: Double) {
    FAST("Fast", 1.0),
    REDUCED("Reduced", 2.0),
}

data class SoundCalibration(val offsetDb: Double, val calibratedAtMs: Long)

data class MotionCalibration(val noiseFloorRms: Double, val gravityMean: Double, val calibratedAtMs: Long)

data class AppSettings(
    val appearance: AppearanceMode = AppearanceMode.ANALOG,
    val accent: AccentTheme = AccentTheme.CYAN,
    val haptics: Boolean = true,
    val keepScreenOn: Boolean = false,
    val refreshRate: RefreshRate = RefreshRate.FAST,
    val batteryMode: BatteryMode = BatteryMode.BALANCED,
    val notifications: Boolean = true,
    // Sound
    val soundCalibration: SoundCalibration? = null,
    val uncalibratedDisplay: UncalibratedDisplay = UncalibratedDisplay.ESTIMATED,
    val exposure: ExposureProfile = ExposureProfile.presets.first(),
    val soundAlertDb: Int = 85,
    // Speed
    val speedUnit: SpeedUnit = SpeedUnit.KMH,
    val gpsIntervalSeconds: Int = 1,
    val speedSmoothing: SpeedSmoothing = SpeedSmoothing.LIGHT,
    val showGpsAccuracy: Boolean = true,
    val speedRange: SpeedRange = SpeedRange.CITY,
    /** Zero disables the alert. Stored in km/h regardless of display unit. */
    val speedAlertKmh: Int = 0,
    // Vibration
    val accelerationUnit: AccelerationUnit = AccelerationUnit.MPS2,
    val vibrationWindowMs: Int = 1000,
    val vibrationSensitivity: VibrationSensitivity = VibrationSensitivity.NORMAL,
    /** Zero disables the alert. */
    val vibrationAlertMps2: Int = 0,
    val noiseFilter: Boolean = true,
    val frequencyAnalysis: Boolean = true,
    val motionCalibration: MotionCalibration? = null,
) {
    val uiIntervalMs: Long get() = (batteryMode.uiIntervalMs * refreshRate.factor).toLong()
}
