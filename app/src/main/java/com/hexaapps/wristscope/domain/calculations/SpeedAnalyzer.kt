package com.hexaapps.wristscope.domain.calculations

import com.hexaapps.wristscope.domain.models.SpeedReading
import com.hexaapps.wristscope.domain.models.SpeedSource
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Platform-neutral location fix. Times come from the monotonic elapsed-realtime clock. */
data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val elapsedMs: Long,
    val horizontalAccuracyM: Double?,
    val speedMps: Double?,
    val speedAccuracyMps: Double?,
)

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_008.8

    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(a)))
    }
}

enum class FixResult { ACCEPTED, STALE, OUT_OF_ORDER, INACCURATE, INVALID }

class SpeedAnalyzer(
    private val smoothingSeconds: Double,
    var staleAfterMs: Long = 5_000,
) {
    private var lastFix: LocationFix? = null
    private var distanceAnchor: LocationFix? = null
    private var smoothed: Double? = null
    private var movingMs = 0L
    private var minimum: Double? = null

    var reading = SpeedReading()
        private set

    fun add(fix: LocationFix, nowMs: Long): FixResult {
        validate(fix, nowMs).let { if (it != FixResult.ACCEPTED) return it }
        val previous = lastFix

        val derived = if (fix.speedMps == null && previous != null) deriveSpeed(previous, fix) else null
        val speed = fix.speedMps ?: derived
        lastFix = fix
        updateDistance(fix)

        if (speed == null) {
            reading = reading.copy(
                horizontalAccuracyM = fix.horizontalAccuracyM,
                distanceM = reading.distanceM,
                fixAgeMs = nowMs - fix.elapsedMs,
            )
            return FixResult.ACCEPTED
        }

        val gapMs = previous?.let { fix.elapsedMs - it.elapsedMs }
        smoothed = smooth(speed, gapMs)
        val shown = smoothed!!.let { if (it < STATIONARY_MPS) 0.0 else it }
        reading = reading.copy(
            speedMps = shown,
            speedAccuracyMps = fix.speedAccuracyMps.takeIf { fix.speedMps != null },
            source = if (fix.speedMps != null) SpeedSource.GNSS else SpeedSource.DERIVED,
            maximumMps = max(reading.maximumMps ?: 0.0, shown),
            horizontalAccuracyM = fix.horizontalAccuracyM,
            fixAgeMs = nowMs - fix.elapsedMs,
        )
        minimum = min(minimum ?: shown, shown)
        return FixResult.ACCEPTED
    }

    val minimumMps: Double? get() = minimum

    /** Clears the live speed once the last fix is too old. Returns true when the signal is lost. */
    fun expire(nowMs: Long): Boolean {
        val fix = lastFix ?: return false
        val age = nowMs - fix.elapsedMs
        val lost = age > staleAfterMs
        reading = if (lost) {
            smoothed = null
            reading.copy(speedMps = null, speedAccuracyMps = null, source = null, fixAgeMs = age)
        } else reading.copy(fixAgeMs = age)
        return lost
    }

    /** Average is distance over the time a position was being tracked, so signal gaps do not dilute it. */
    private fun updateDistance(fix: LocationFix) {
        val anchor = distanceAnchor
        if (anchor == null || fix.elapsedMs - anchorSeenMs > MAX_BRIDGED_GAP_MS) {
            distanceAnchor = fix
            anchorSeenMs = fix.elapsedMs
            return
        }
        movingMs += fix.elapsedMs - anchorSeenMs
        anchorSeenMs = fix.elapsedMs
        val step = GeoMath.distanceMeters(anchor.latitude, anchor.longitude, fix.latitude, fix.longitude)
        // Position noise while standing still must not add distance, so the anchor only moves
        // after a displacement larger than the uncertainty of the fix.
        val gate = max(MIN_STEP_M, (fix.horizontalAccuracyM ?: MIN_STEP_M) * 0.5)
        val stationary = fix.speedMps != null && fix.speedMps < STATIONARY_MPS
        if (step >= gate && !stationary) {
            distanceAnchor = fix
            reading = reading.copy(distanceM = reading.distanceM + step)
        }
        if (movingMs > 0) reading = reading.copy(averageMps = reading.distanceM / (movingMs / 1000.0))
    }

    private var anchorSeenMs = 0L

    /** Call when pausing so movement during the pause is not counted. */
    fun breakTrack() {
        distanceAnchor = null
        lastFix = null
        smoothed = null
        reading = reading.copy(speedMps = null, speedAccuracyMps = null, source = null, fixAgeMs = null)
    }

    private fun validate(fix: LocationFix, nowMs: Long): FixResult {
        val previous = lastFix
        return when {
            !fix.latitude.isFinite() || !fix.longitude.isFinite() ||
                fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0 -> FixResult.INVALID
            fix.speedMps != null && (!fix.speedMps.isFinite() || fix.speedMps !in 0.0..MAX_SPEED_MPS) ->
                FixResult.INVALID
            nowMs - fix.elapsedMs > staleAfterMs -> FixResult.STALE
            previous != null && fix.elapsedMs <= previous.elapsedMs -> FixResult.OUT_OF_ORDER
            fix.horizontalAccuracyM == null || !fix.horizontalAccuracyM.isFinite() ||
                fix.horizontalAccuracyM > MAX_ACCURACY_M -> FixResult.INACCURATE
            else -> FixResult.ACCEPTED
        }
    }

    private fun deriveSpeed(from: LocationFix, to: LocationFix): Double? {
        val seconds = (to.elapsedMs - from.elapsedMs) / 1000.0
        if (seconds !in 0.2..30.0) return null
        val distance = GeoMath.distanceMeters(from.latitude, from.longitude, to.latitude, to.longitude)
        val uncertainty = max(from.horizontalAccuracyM ?: return null, to.horizontalAccuracyM ?: return null)
        // Displacement inside the position uncertainty says nothing about speed.
        if (distance < uncertainty) return null
        return (distance / seconds).takeIf { it <= MAX_SPEED_MPS }
    }

    private fun smooth(speed: Double, gapMs: Long?): Double {
        val previous = smoothed
        if (previous == null || gapMs == null || smoothingSeconds <= 0) return speed
        val alpha = 1 - exp(-(gapMs / 1000.0) / smoothingSeconds)
        return previous + alpha * (speed - previous)
    }

    companion object {
        const val MAX_ACCURACY_M = 50.0
        const val MAX_SPEED_MPS = 150.0
        const val STATIONARY_MPS = 0.3
        const val MIN_STEP_M = 3.0
        const val MAX_BRIDGED_GAP_MS = 30_000L
    }
}
