package com.example.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.data.model.Alarm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin

class AlarmSoundPlayer(private val context: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private var synthJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default)
    private var vibratorJob: Job? = null
    private var isPlaying = false

    private val vibrator: Vibrator by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    fun play(soundType: String, isVibrate: Boolean = true, loop: Boolean = true) {
        stop()
        isPlaying = true

        if (isVibrate) {
            startVibration(loop)
        }

        if (soundType == Alarm.SOUND_DEFAULT) {
            playSystemDefaultRingtone(loop)
        } else {
            playSynthesizedTone(soundType, loop)
        }
    }

    private fun playSystemDefaultRingtone(loop: Boolean) {
        try {
            var alertUri: Uri? = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            if (alertUri == null) {
                alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            }
            if (alertUri == null) {
                alertUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }

            if (alertUri != null) {
                mediaPlayer = MediaPlayer().apply {
                    setDataSource(context, alertUri)
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    isLooping = loop
                    prepare()
                    start()
                }
            } else {
                // Fallback to synth tone if uri is null
                playSynthesizedTone(Alarm.SOUND_DIGITAL_BEEP, loop)
            }
        } catch (e: Exception) {
            Log.e("AlarmSoundPlayer", "Failed to play default system ringtone, falling back to synth", e)
            playSynthesizedTone(Alarm.SOUND_DIGITAL_BEEP, loop)
        }
    }

    private fun playSynthesizedTone(soundType: String, loop: Boolean) {
        synthJob = scope.launch {
            val sampleRate = 44100
            val minBufferSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = (sampleRate * 0.5).toInt() * 2 // 0.5 sec buffer

            val audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBufferSize, bufferSize))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            try {
                audioTrack.play()
                var iteration = 0

                while (isActive && (loop || iteration < 3)) {
                    iteration++
                    when (soundType) {
                        Alarm.SOUND_DIGITAL_BEEP -> {
                            // High pitch rapid beeps (Beep Beep Beep)
                            playPatternTones(audioTrack, sampleRate, listOf(880.0, 1174.0), 120, 80, 4)
                            delay(400)
                        }
                        Alarm.SOUND_GENTLE_CHIME -> {
                            // Gentle arpeggio (C5, E5, G5, C6)
                            playMelody(audioTrack, sampleRate, listOf(523.25, 659.25, 783.99, 1046.50), 220)
                            delay(600)
                        }
                        Alarm.SOUND_RADIANT_BELL -> {
                            // Bright morning harmonic bell (D5, F#5, A5, D6)
                            playMelody(audioTrack, sampleRate, listOf(587.33, 739.99, 880.00, 1174.66), 180)
                            delay(500)
                        }
                        Alarm.SOUND_ENERGETIC_PULSE -> {
                            // Fast ascending alert tones
                            playPatternTones(audioTrack, sampleRate, listOf(659.25, 880.0, 1318.5), 90, 50, 3)
                            delay(300)
                        }
                        Alarm.SOUND_NATURE_BREEZE -> {
                            // Soft soothing interval tones
                            playMelody(audioTrack, sampleRate, listOf(440.0, 554.37, 659.25, 880.0), 300)
                            delay(700)
                        }
                        else -> {
                            playPatternTones(audioTrack, sampleRate, listOf(880.0), 150, 100, 3)
                            delay(500)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("AlarmSoundPlayer", "Synth playback error", e)
            } finally {
                try {
                    audioTrack.stop()
                    audioTrack.release()
                } catch (_: Exception) {}
            }
        }
    }

    private fun playPatternTones(
        audioTrack: AudioTrack,
        sampleRate: Int,
        freqs: List<Double>,
        durationMs: Int,
        silenceMs: Int,
        repeatCount: Int
    ) {
        val numSamples = (sampleRate * (durationMs / 1000.0)).toInt()
        val buffer = ShortArray(numSamples)
        val silenceSamples = (sampleRate * (silenceMs / 1000.0)).toInt()
        val silenceBuffer = ShortArray(silenceSamples)

        for (r in 0 until repeatCount) {
            val freq = freqs[r % freqs.size]
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                // Apply attack-decay envelope to prevent clicking
                val envelope = when {
                    i < 200 -> i / 200.0
                    i > numSamples - 200 -> (numSamples - i) / 200.0
                    else -> 1.0
                }
                val sample = sin(2 * Math.PI * freq * t) * envelope
                buffer[i] = (sample * Short.MAX_VALUE * 0.85).toInt().toShort()
            }
            audioTrack.write(buffer, 0, buffer.size)
            if (silenceMs > 0) {
                audioTrack.write(silenceBuffer, 0, silenceBuffer.size)
            }
        }
    }

    private fun playMelody(
        audioTrack: AudioTrack,
        sampleRate: Int,
        notes: List<Double>,
        noteDurationMs: Int
    ) {
        for (freq in notes) {
            val numSamples = (sampleRate * (noteDurationMs / 1000.0)).toInt()
            val buffer = ShortArray(numSamples)
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                val envelope = when {
                    i < 300 -> i / 300.0
                    i > numSamples - 500 -> (numSamples - i) / 500.0
                    else -> 1.0
                }
                val harmonic = sin(2 * Math.PI * freq * t) * 0.7 + sin(2 * Math.PI * freq * 2 * t) * 0.3
                buffer[i] = (harmonic * envelope * Short.MAX_VALUE * 0.8).toInt().toShort()
            }
            audioTrack.write(buffer, 0, buffer.size)
        }
    }

    private fun startVibration(loop: Boolean) {
        vibratorJob = scope.launch {
            val pattern = longArrayOf(0, 500, 300, 500, 600)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val repeatIndex = if (loop) 0 else -1
                val effect = VibrationEffect.createWaveform(pattern, repeatIndex)
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                val repeatIndex = if (loop) 0 else -1
                vibrator.vibrate(pattern, repeatIndex)
            }
        }
    }

    fun stop() {
        isPlaying = false
        synthJob?.cancel()
        synthJob = null
        vibratorJob?.cancel()
        vibratorJob = null
        try {
            vibrator.cancel()
        } catch (_: Exception) {}

        mediaPlayer?.let {
            try {
                if (it.isPlaying) {
                    it.stop()
                }
                it.release()
            } catch (_: Exception) {}
            mediaPlayer = null
        }
    }
}
