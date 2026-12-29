package com.hexaapps.wristscope.domain.models

/** Metric keys used in stored sessions and exports. Values are always SI or dB. */
object MetricKey {
    const val EQUIVALENT = "leq_db"
    const val PEAK_LEVEL = "lcpeak_db"
    const val DOSE = "dose_percent"
    const val TWA = "twa_db"
    const val DISTANCE = "distance_m"
    const val PEAK_ACCELERATION = "peak_mps2"
    const val FREQUENCY = "dominant_frequency_hz"
    const val FREQUENCY_CONFIDENCE = "frequency_confidence"
    const val SAMPLING = "sampling_hz"
}

/**
 * A stored measurement session.
 *
 * [average] is the energy average (Leq) for sound, distance over time for speed, and session RMS
 * for vibration.
 */
data class MeasurementSession(
    val id: Long = 0,
    val type: InstrumentType,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val durationMs: Long,
    val minimum: Double?,
    val maximum: Double?,
    val average: Double?,
    val metrics: Map<String, Double> = emptyMap(),
    val configuration: Map<String, String> = emptyMap(),
    val calibration: String,
    val sensorInfo: String,
    /** False while recording, and stays false if the process died before the session was stopped. */
    val completed: Boolean = true,
)
