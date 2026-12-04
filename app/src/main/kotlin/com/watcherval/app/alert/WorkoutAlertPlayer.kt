package com.watcherval.app.alert

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Plays haptic buzzes and synthesized audio pings for interval transitions and workout completion.
 *
 * Uses ALARM usage attributes (like Wear OS's built-in Clock timer) so cues are not suppressed
 * by Wear OS notification Zen/Focus restrictions while still honoring ringer mode and system volume.
 */
class WorkoutAlertPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Vibrator::class.java)
        }
    }

    private val intervalPingPcm: ShortArray by lazy { synthesizeIntervalPing() }
    private val completeChimePcm: ShortArray by lazy { synthesizeCompleteChime() }

    /**
     * Single vibration + single ping for set/interval changes.
     */
    fun playIntervalAlert() {
        vibrateSingle()
        scope.launch {
            playPcmBlocking(intervalPingPcm)
        }
    }

    /**
     * Double vibration + double ping for workout completion (fire-and-forget).
     */
    fun playWorkoutCompleteAlert() {
        vibrateDouble()
        scope.launch {
            playPcmBlocking(completeChimePcm)
        }
    }

    /**
     * Double vibration + double ping for workout completion, suspending until playback
     * completes so a stopping foreground service does not cut off the cues.
     */
    suspend fun playWorkoutCompleteAlertAndWait() {
        vibrateDouble()
        val playedAudio = withContext(Dispatchers.IO) {
            playPcmBlocking(completeChimePcm)
        }
        if (!playedAudio) {
            delay(COMPLETE_VIBRATION_WAIT_MS)
        }
    }

    fun release() {
        scope.cancel()
    }

    private fun vibrateSingle() {
        val vib = vibrator ?: return
        val amplitude = if (vib.hasAmplitudeControl()) 255 else VibrationEffect.DEFAULT_AMPLITUDE
        val effect = VibrationEffect.createOneShot(220L, amplitude)
        vibrateEffect(vib, effect)
    }

    private fun vibrateDouble() {
        val vib = vibrator ?: return
        val timings = longArrayOf(0L, 220L, 120L, 300L)
        val effect = if (vib.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, intArrayOf(0, 255, 0, 255), -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }
        vibrateEffect(vib, effect)
    }

    private fun vibrateEffect(vib: Vibrator, effect: VibrationEffect) {
        if (audioManager?.ringerMode == AudioManager.RINGER_MODE_SILENT) return
        if (!vib.hasVibrator()) return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vib.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vib.vibrate(effect, attrs)
            }
        } catch (_: Exception) {
            // Ignore hardware vibration failures on unsupported devices/emulators
        }
    }

    private suspend fun playPcmBlocking(pcm: ShortArray): Boolean {
        val manager = audioManager ?: return false
        if (manager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        if (manager.getStreamVolume(AudioManager.STREAM_ALARM) <= 0) return false

        var track: AudioTrack? = null
        return try {
            val byteLength = pcm.size * 2
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val format = AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(byteLength)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()

            val durationMs = (pcm.size * 1000L) / SAMPLE_RATE
            delay(durationMs + 120L)
            true
        } catch (_: Exception) {
            false
        } finally {
            try {
                track?.stop()
            } catch (_: Exception) {
            }
            try {
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun synthesizeIntervalPing(): ShortArray {
        val durationSec = 0.28
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val attack = min(1.0, t / 0.008)
            val decay = exp(-t * 13.0)
            val wave = sin(2.0 * PI * 880.0 * t) + 0.3 * sin(2.0 * PI * 1760.0 * t)
            val sample = (wave / 1.3) * attack * decay * 0.95
            out[i] = (sample * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    private fun synthesizeCompleteChime(): ShortArray {
        val durationSec = 0.68
        val count = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(count)
        val notes = doubleArrayOf(880.0, 1318.51) // A5 -> E6 double ping
        val noteStarts = doubleArrayOf(0.0, 0.22)

        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            var mix = 0.0
            for (n in notes.indices) {
                val nt = t - noteStarts[n]
                if (nt >= 0.0) {
                    val attack = min(1.0, nt / 0.008)
                    val decayRate = if (n == notes.lastIndex) 9.5 else 13.0
                    val decay = exp(-nt * decayRate)
                    val tone = sin(2.0 * PI * notes[n] * nt) + 0.25 * sin(2.0 * PI * notes[n] * 2.0 * nt)
                    mix += (tone / 1.25) * attack * decay * 0.95
                }
            }
            out[i] = (mix.coerceIn(-1.0, 1.0) * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    companion object {
        private const val SAMPLE_RATE = 44_100
        private const val COMPLETE_VIBRATION_WAIT_MS = 720L
    }
}
