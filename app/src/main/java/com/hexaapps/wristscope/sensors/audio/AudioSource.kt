package com.hexaapps.wristscope.sensors.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import com.hexaapps.wristscope.sensors.SensorException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

class AudioBlock(val samples: ShortArray, val sampleRate: Int)

interface AudioSource {
    val isAvailable: Boolean
    val description: String
    fun blocks(): Flow<AudioBlock>
}

/** Mono 16-bit microphone capture. PCM stays in memory and is dropped after analysis. */
class MicrophoneSource(private val context: Context) : AudioSource {
    private val unprocessed: Boolean by lazy {
        context.getSystemService(AudioManager::class.java)
            .getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
    }

    override val isAvailable: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    // VOICE_RECOGNITION is the CDD-recommended source without automatic gain control.
    override val description: String
        get() = if (unprocessed) "Microphone, unprocessed" else "Microphone, voice recognition source"

    @SuppressLint("MissingPermission")
    override fun blocks(): Flow<AudioBlock> = flow {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SensorException("Microphone permission is not granted")
        }
        val record = open()
        try {
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw SensorException("Microphone is in use by another app")
            }
            val rate = record.sampleRate
            val buffer = ShortArray(rate / BLOCKS_PER_SECOND)
            while (currentCoroutineContext().isActive) {
                val read = record.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                if (read < 0) throw SensorException("Microphone stopped delivering audio ($read)")
                if (read > 0) emit(AudioBlock(buffer.copyOf(read), rate))
            }
        } finally {
            runCatching { record.stop() }
            record.release()
        }
    }.flowOn(Dispatchers.IO)

    @SuppressLint("MissingPermission")
    private fun open(): AudioRecord {
        val source = if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED
        else MediaRecorder.AudioSource.VOICE_RECOGNITION
        for (rate in intArrayOf(48_000, 44_100, 16_000)) {
            val minimum = AudioRecord.getMinBufferSize(
                rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minimum <= 0) continue
            val record = runCatching {
                AudioRecord(
                    source, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minimum, rate), // half a second of 16-bit audio
                )
            }.getOrNull() ?: continue
            if (record.state == AudioRecord.STATE_INITIALIZED) return record
            record.release()
        }
        throw SensorException("Microphone could not be opened")
    }

    private companion object {
        const val BLOCKS_PER_SECOND = 20
    }
}
