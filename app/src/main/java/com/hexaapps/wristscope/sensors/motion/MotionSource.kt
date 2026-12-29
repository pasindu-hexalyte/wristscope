package com.hexaapps.wristscope.sensors.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import com.hexaapps.wristscope.sensors.SensorException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

enum class MotionKind { ACCELERATION, ANGULAR_RATE }

class MotionSample(val kind: MotionKind, val timeNs: Long, val x: Double, val y: Double, val z: Double)

interface MotionSource {
    val isAvailable: Boolean
    val hasGyroscope: Boolean

    /** Highest accelerometer rate the hardware reports, or null when it does not say. */
    val maximumRateHz: Double?
    val description: String
    fun samples(periodUs: Int): Flow<MotionSample>
}

class DeviceMotionSource(context: Context) : MotionSource {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val accelerometer: Sensor? = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    override val isAvailable: Boolean get() = accelerometer != null
    override val hasGyroscope: Boolean get() = gyroscope != null
    override val maximumRateHz: Double?
        get() = accelerometer?.minDelay?.takeIf { it > 0 }?.let { 1_000_000.0 / it }
    override val description: String
        get() = accelerometer?.let { "${it.name}${if (hasGyroscope) " + gyroscope" else ", no gyroscope"}" }
            ?: "No accelerometer"

    override fun samples(periodUs: Int): Flow<MotionSample> = callbackFlow {
        val sensor = accelerometer ?: throw SensorException("This watch has no accelerometer")
        val thread = HandlerThread("wristscope-motion").apply { start() }
        val handler = Handler(thread.looper)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val kind = if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) MotionKind.ACCELERATION
                else MotionKind.ANGULAR_RATE
                val v = event.values
                trySend(MotionSample(kind, event.timestamp, v[0].toDouble(), v[1].toDouble(), v[2].toDouble()))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val period = maxOf(periodUs, sensor.minDelay)
        if (!manager.registerListener(listener, sensor, period, BATCH_LATENCY_US, handler)) {
            thread.quitSafely()
            throw SensorException("The accelerometer could not be started")
        }
        // The gyroscope only separates arm movement from vibration, so a slow rate is enough.
        gyroscope?.let { manager.registerListener(listener, it, GYRO_PERIOD_US, BATCH_LATENCY_US, handler) }
        awaitClose {
            manager.unregisterListener(listener)
            thread.quitSafely()
        }
    }.buffer(Channel.UNLIMITED)

    private companion object {
        const val BATCH_LATENCY_US = 100_000
        const val GYRO_PERIOD_US = 20_000
    }
}
