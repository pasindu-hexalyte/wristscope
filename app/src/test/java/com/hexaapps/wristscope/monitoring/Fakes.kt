package com.hexaapps.wristscope.monitoring

import com.hexaapps.wristscope.domain.calculations.LocationFix
import com.hexaapps.wristscope.sensors.SensorException
import com.hexaapps.wristscope.sensors.audio.AudioBlock
import com.hexaapps.wristscope.sensors.audio.AudioSource
import com.hexaapps.wristscope.sensors.location.LocationSource
import com.hexaapps.wristscope.sensors.motion.MotionKind
import com.hexaapps.wristscope.sensors.motion.MotionSample
import com.hexaapps.wristscope.sensors.motion.MotionSource
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Test doubles only. The app itself has no simulated sensor. */
class FakeAudio(override val isAvailable: Boolean = true) : AudioSource {
    override val description = "Test microphone"
    val open = AtomicInteger()
    val opened = AtomicInteger()
    @Volatile var failure: String? = null

    override fun blocks(): Flow<AudioBlock> = flow {
        open.incrementAndGet()
        opened.incrementAndGet()
        try {
            var n = 0
            while (true) {
                failure?.let { throw SensorException(it) }
                emit(AudioBlock(ShortArray(2400) { (3276 * sin(2 * PI * 1000 * n++ / 48_000.0)).toInt().toShort() }, 48_000))
                delay(10)
            }
        } finally {
            open.decrementAndGet()
        }
    }
}

class FakeLocation(override val isAvailable: Boolean = true) : LocationSource {
    override val description = "Test location"
    override val isEnabled = true
    override fun fixes(intervalMs: Long): Flow<LocationFix> = flow { awaitCancellation() }
}

class FakeMotion(override val isAvailable: Boolean = true) : MotionSource {
    override val hasGyroscope = false
    override val maximumRateHz = 100.0
    override val description = "Test accelerometer"
    override fun samples(periodUs: Int): Flow<MotionSample> = flow {
        var i = 0L
        while (true) {
            repeat(20) {
                emit(MotionSample(MotionKind.ACCELERATION, i * 10_000_000, sin(2 * PI * 12 * i / 100.0), 0.0, 9.80665))
                i++
            }
            delay(10)
        }
    }
}
