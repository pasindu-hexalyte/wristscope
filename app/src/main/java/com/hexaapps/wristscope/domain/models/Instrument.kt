package com.hexaapps.wristscope.domain.models

enum class InstrumentType { SOUND, SPEED, VIBRATION }

enum class SessionPhase { IDLE, RUNNING, PAUSED }

/** What the sensor behind an instrument can currently do. */
enum class SensorStatus {
    /** Hardware exists; nothing is being acquired. */
    READY,

    /** Acquisition started but no trustworthy measurement has arrived yet. */
    WAITING,

    /** Valid measurements are arriving. */
    MEASURING,

    /** Measurements were arriving and have stopped, so the last value is no longer shown. */
    SIGNAL_LOST,
    PERMISSION_REQUIRED,
    UNAVAILABLE,
    ERROR,
}

/** One aggregated history bucket. Raw sensor samples are never stored. */
data class HistoryPoint(
    val offsetMs: Long,
    val average: Float,
    val maximum: Float,
)

/** Observable state of an instrument, independent from how it is drawn. */
data class MonitorState<R>(
    val phase: SessionPhase,
    val status: SensorStatus,
    val elapsedMs: Long,
    val reading: R,
    val history: List<HistoryPoint> = emptyList(),
    val alertActive: Boolean = false,
    val message: String? = null,
)

data class SoundReading(
    /** Time-weighted level on the active scale, or null when nothing has been measured. */
    val level: Double? = null,
    val minimum: Double? = null,
    val maximum: Double? = null,
    /** Energy-averaged level for the session (LAeq / LCeq / LZeq depending on weighting). */
    val equivalent: Double? = null,
    /** C-weighted peak. */
    val peak: Double? = null,
    val dosePercent: Double? = null,
    val twa: Double? = null,
    val weighting: FrequencyWeighting = FrequencyWeighting.A,
    val scale: SoundScale = SoundScale.ESTIMATED,
    val clipped: Boolean = false,
)

/** What the numbers in a [SoundReading] are referenced to. */
enum class SoundScale {
    /** User supplied an offset from a reference meter. */
    CALIBRATED,

    /** Nominal Android microphone sensitivity assumed; not verified on this watch. */
    ESTIMATED,

    /** Relative to digital full scale; not a sound pressure level. */
    DBFS,
}

enum class SpeedSource { GNSS, DERIVED }

data class SpeedReading(
    /** Null whenever there is no fresh, reliable fix. */
    val speedMps: Double? = null,
    val speedAccuracyMps: Double? = null,
    val source: SpeedSource? = null,
    val maximumMps: Double? = null,
    val averageMps: Double? = null,
    val distanceM: Double = 0.0,
    val horizontalAccuracyM: Double? = null,
    val fixAgeMs: Long? = null,
)

enum class MotionContext { UNKNOWN, STILL, WRIST_MOVEMENT, VIBRATION }

data class Spectrum(
    val magnitudes: List<Float>,
    val maxFrequencyHz: Double,
    val dominantHz: Double?,
    /** Share of spectral energy concentrated around the dominant peak, 0..1. */
    val confidence: Double,
)

data class VibrationReading(
    val rms: Double? = null,
    val magnitude: Double? = null,
    /** Highest dynamic acceleration inside the current window. */
    val windowPeak: Double? = null,
    /** Highest dynamic acceleration in the session. */
    val sessionPeak: Double? = null,
    val maximumRms: Double? = null,
    val sessionRms: Double? = null,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val z: Double = 0.0,
    val angularRateRms: Double? = null,
    val samplingHz: Double? = null,
    val waveform: List<Float> = emptyList(),
    val spectrum: Spectrum? = null,
    val context: MotionContext = MotionContext.UNKNOWN,
    val gyroscopeAvailable: Boolean = false,
)
