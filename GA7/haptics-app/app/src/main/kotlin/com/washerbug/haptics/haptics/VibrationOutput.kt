package com.washerbug.haptics.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

data class HardwareHapticsInfo(
    val hasVibrator: Boolean,
    val hasAmplitudeControl: Boolean,
    val supportsEnvelopeEffects: Boolean,
    val deviceLabel: String,
)

interface VibrationOutput {
    val hardwareInfo: HardwareHapticsInfo
    fun playHapticChunk(waveform: HapticWaveform)
    fun playBuzzerChunk(waveform: BuzzerWaveform)
    fun playHoldChunk(intensity: Float, mode: OutputMode, durationMs: Long = 1100L)
    fun playManualPulse(onMs: Long, offMs: Long, repeat: Boolean, intensity: Float, mode: OutputMode)
    fun cancel()
}

class SystemVibratorOutput(context: Context) : VibrationOutput {
    private val vibrator: Vibrator = run {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        manager.defaultVibrator
    }

    override val hardwareInfo: HardwareHapticsInfo = run {
        val hasVib = vibrator.hasVibrator()
        val hasAmp = hasVib && vibrator.hasAmplitudeControl()
        val supportsEnv = hasVib && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
            vibrator.areEnvelopeEffectsSupported()
        val model = Build.MODEL.takeIf { it.isNotBlank() } ?: "Android device"
        HardwareHapticsInfo(
            hasVibrator = hasVib,
            hasAmplitudeControl = hasAmp,
            supportsEnvelopeEffects = supportsEnv,
            deviceLabel = model,
        )
    }

    override fun playHapticChunk(waveform: HapticWaveform) {
        if (!hardwareInfo.hasVibrator || waveform.timings.isEmpty()) return
        if (waveform.amplitudes.all { it == 0 }) {
            cancel()
            return
        }
        if (!hardwareInfo.hasAmplitudeControl) {
            val intensities = FloatArray(waveform.amplitudes.size) { i ->
                waveform.amplitudes[i] / 255f
            }
            playBuzzerChunk(HapticMapper.buildBuzzerPwmFromIntensities(intensities))
            return
        }
        val effect = VibrationEffect.createWaveform(waveform.timings, waveform.amplitudes, -1)
        vibrateWithMediaAttributes(effect)
    }

    override fun playBuzzerChunk(waveform: BuzzerWaveform) {
        if (!hardwareInfo.hasVibrator || waveform.timings.size < 2) return
        // Ensure at least one ON duration is > 0 before sending to VibratorService
        var hasOn = false
        for (i in 1 until waveform.timings.size step 2) {
            if (waveform.timings[i] > 0L) {
                hasOn = true
                break
            }
        }
        if (!hasOn) {
            cancel()
            return
        }
        val effect = VibrationEffect.createWaveform(waveform.timings, -1)
        vibrateWithMediaAttributes(effect)
    }

    override fun playHoldChunk(intensity: Float, mode: OutputMode, durationMs: Long) {
        if (!hardwareInfo.hasVibrator) return
        val clamped = intensity.coerceIn(0f, 1f)
        if (clamped < 0.02f) {
            cancel()
            return
        }
        val safeDuration = durationMs.coerceIn(100L, 4000L)
        val effect = when {
            mode == OutputMode.HAPTIC && hardwareInfo.hasAmplitudeControl -> {
                val amp = HapticMapper.toHapticAmplitude(clamped)
                if (amp <= 0) {
                    cancel()
                    return
                }
                VibrationEffect.createOneShot(safeDuration, amp)
            }
            else -> {
                val timings = HapticMapper.buildManualBuzzerPulseTimings(
                    onMs = safeDuration,
                    offMs = 0L,
                    intensity = clamped,
                )
                VibrationEffect.createWaveform(timings, -1)
            }
        }
        vibrateWithMediaAttributes(effect)
    }

    override fun playManualPulse(
        onMs: Long,
        offMs: Long,
        repeat: Boolean,
        intensity: Float,
        mode: OutputMode,
    ) {
        if (!hardwareInfo.hasVibrator) return
        val safeOn = onMs.coerceIn(20L, 5000L)
        val safeOff = offMs.coerceIn(0L, 5000L)
        val clamped = intensity.coerceIn(0f, 1f)

        if (mode == OutputMode.HAPTIC && hardwareInfo.hasAmplitudeControl) {
            if (!repeat && hardwareInfo.supportsEnvelopeEffects && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                val envelope = buildSinglePulseEnvelope(safeOn, clamped)
                if (envelope != null) {
                    vibrateWithMediaAttributes(envelope)
                    return
                }
            }
            val amp = HapticMapper.toHapticAmplitude(clamped)
            if (amp <= 0) {
                cancel()
                return
            }
            val effect = if (repeat) {
                val gap = safeOff.coerceAtLeast(20L)
                VibrationEffect.createWaveform(
                    longArrayOf(safeOn, gap),
                    intArrayOf(amp, 0),
                    0,
                )
            } else {
                VibrationEffect.createOneShot(safeOn, amp)
            }
            vibrateWithMediaAttributes(effect)
        } else {
            val timings = HapticMapper.buildManualBuzzerPulseTimings(
                onMs = safeOn,
                offMs = if (repeat) safeOff.coerceAtLeast(20L) else safeOff,
                intensity = clamped,
            )
            val repeatIndex = if (repeat) 0 else -1
            val effect = VibrationEffect.createWaveform(timings, repeatIndex)
            vibrateWithMediaAttributes(effect)
        }
    }

    override fun cancel() {
        vibrator.cancel()
    }

    private fun buildSinglePulseEnvelope(onMs: Long, intensity: Float): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        return try {
            val info = vibrator.envelopeEffectInfo
            val minPt = info.minControlPointDurationMillis.coerceAtLeast(10L)
            val maxPt = info.maxControlPointDurationMillis
            if (onMs < minPt * 2 || onMs > info.maxDurationMillis) return null

            val attack = minOf(30L, onMs / 4).coerceAtLeast(minPt)
            val release = minOf(35L, onMs / 4).coerceAtLeast(minPt)
            val hold = (onMs - attack - release).coerceAtLeast(0L)
            val sharpness = (0.35f + intensity * 0.45f).coerceIn(0f, 1f)

            val builder = VibrationEffect.BasicEnvelopeBuilder()
                .setInitialSharpness(sharpness)
                .addControlPoint(intensity, sharpness, attack.coerceAtMost(maxPt))
            if (hold >= minPt) {
                builder.addControlPoint(intensity, sharpness, hold.coerceAtMost(maxPt))
            }
            builder.addControlPoint(0f, sharpness, release.coerceAtMost(maxPt))
            builder.build()
        } catch (e: Exception) {
            Log.w("SystemVibratorOutput", "Envelope fallback to waveform: ${e.message}")
            null
        }
    }

    private fun vibrateWithMediaAttributes(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_MEDIA)
                .build()
            vibrator.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            val attrs = AudioAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, attrs)
        }
    }
}
