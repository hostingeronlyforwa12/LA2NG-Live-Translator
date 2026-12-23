package com.suaralive.translator.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Capture audio ultra-low-latency (16 kHz, 16-bit, mono, little-endian PCM).
 * Chunk 1,280 bytes (~40 ms) + prioritas thread URGENT_AUDIO untuk meminimalkan delay.
 */
class InternalAudioCaptureManager(
    private val onAudioChunk: (ByteArray) -> Unit,
    private val onError: (String) -> Unit
) {
    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        // 16,000 samples/s * 2 bytes/sample * 0.08s = 2,560 bytes (80ms sweet-spot: cepat & tidak skip kata)
        const val CHUNK_SIZE_BYTES = 2_560
    }

    private var audioRecord: AudioRecord? = null
    private var captureJob: Job? = null

    @SuppressLint("MissingPermission")
    fun startInternalCapture(scope: CoroutineScope, mediaProjection: MediaProjection) {
        stop()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            onError("Audio internal butuh Android 10 (API 29) ke atas.")
            return
        }

        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AUDIO_FORMAT)
            .setSampleRate(SAMPLE_RATE_HZ)
            .setChannelMask(CHANNEL_CONFIG)
            .build()

        val minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
        val bufferSize = maxOf(minBufSize, CHUNK_SIZE_BYTES * 4)

        try {
            val recorder = AudioRecord.Builder()
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSize)
                .setAudioPlaybackCaptureConfig(captureConfig)
                .build()

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                onError("AudioPlaybackCapture gagal. Aplikasi sumber mungkin memblokir capture.")
                recorder.release()
                return
            }

            audioRecord = recorder
            startReadLoop(scope, recorder)
        } catch (e: Exception) {
            onError("Error internal audio: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    fun startMicCapture(scope: CoroutineScope) {
        stop()
        val minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
        val bufferSize = maxOf(minBufSize, CHUNK_SIZE_BYTES * 4)

        try {
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE_HZ,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                onError("Gagal menginisialisasi mikrofon.")
                recorder.release()
                return
            }
            audioRecord = recorder
            startReadLoop(scope, recorder)
        } catch (e: Exception) {
            onError("Error mikrofon: ${e.message}")
        }
    }

    private fun startReadLoop(scope: CoroutineScope, recorder: AudioRecord) {
        recorder.startRecording()
        captureJob = scope.launch(Dispatchers.IO) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val chunkBuffer = ByteArray(CHUNK_SIZE_BYTES)
            var filled = 0

            while (isActive) {
                val read = recorder.read(chunkBuffer, filled, CHUNK_SIZE_BYTES - filled)
                if (read > 0) {
                    filled += read
                    if (filled == CHUNK_SIZE_BYTES) {
                        onAudioChunk(chunkBuffer.copyOf())
                        filled = 0
                    }
                } else if (read < 0) {
                    onError("AudioRecord error: $read")
                    break
                }
            }
        }
    }

    fun stop() {
        captureJob?.cancel()
        captureJob = null
        audioRecord?.let {
            try {
                if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    it.stop()
                }
                it.release()
            } catch (_: Exception) {
            }
        }
        audioRecord = null
    }
}
