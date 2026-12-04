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
    val supportsCompositionPrimitives: Boolean,
    val supportsEnvelopeEffects: Boolean,
    val deviceLabel: String,
)

interface VibrationOutput {
    val hardwareInfo: HardwareHapticsInfo
    fun playWasherTapChunk(chunk: WasherTapChunk)
    fun startDryerSteadyBuzz()
    fun playHoldContinuous(intensity: Float)
    fun playManualPulse(onMs: Long, offMs: Long, repeat: Boolean, intensity: Float)
    fun cancel()
}

class SystemVibratorOutput(context: Context) : VibrationOutput {
    private val vibrator: Vibrator = run {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        manager.defaultVibrator
    }

    private val supportsLowTick: Boolean
    private val supportsTick: Boolean
    private val supportsClick: Boolean

    override val hardwareInfo: HardwareHapticsInfo

    init {
        val hasVib = vibrator.hasVibrator()
        val hasAmp = hasVib && vibrator.hasAmplitudeControl()
        val primSupport = if (hasVib) {
            vibrator.arePrimitivesSupported(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                VibrationEffect.Composition.PRIMITIVE_TICK,
                VibrationEffect.Composition.PRIMITIVE_CLICK,
            )
        } else {
            booleanArrayOf(false, false, false)
        }
        supportsLowTick = primSupport.getOrElse(0) { false }
        supportsTick = primSupport.getOrElse(1) { false }
        supportsClick = primSupport.getOrElse(2) { false }

        val supportsEnv = hasVib && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA &&
            vibrator.areEnvelopeEffectsSupported()
        val model = Build.MODEL.takeIf { it.isNotBlank() } ?: "Android device"
        hardwareInfo = HardwareHapticsInfo(
            hasVibrator = hasVib,
            hasAmplitudeControl = hasAmp,
            supportsCompositionPrimitives = supportsLowTick || supportsTick || supportsClick,
            supportsEnvelopeEffects = supportsEnv,
            deviceLabel = model,
        )
    }

    override fun playWasherTapChunk(chunk: WasherTapChunk) {
        if (!hardwareInfo.hasVibrator || chunk.events.isEmpty()) return

        if (hardwareInfo.supportsCompositionPrimitives) {
            val composition = VibrationEffect.startComposition()
            for (event in chunk.events) {
                val primitiveId = resolvePrimitiveId(event.kind)
                val safeScale = event.scale.coerceIn(0.05f, 1.0f)
                val safePause = event.pauseBeforeMs.coerceAtLeast(0)
                composition.addPrimitive(primitiveId, safeScale, safePause)
            }
            vibrateWithAttributes(composition.compose())
            return
        }

        // Fallback for devices without composition primitives: short low/medium pulses with clear gaps.
        if (hardwareInfo.hasAmplitudeControl) {
            val timings = ArrayList<Long>(chunk.events.size * 2)
            val amplitudes = ArrayList<Int>(chunk.events.size * 2)
            for (event in chunk.events) {
                if (event.pauseBeforeMs > 0) {
                    timings.add(event.pauseBeforeMs.toLong())
                    amplitudes.add(0)
                }
                timings.add(event.fallbackPulseMs)
                amplitudes.add(event.fallbackAmplitude.coerceIn(1, 255))
            }
            val effect = VibrationEffect.createWaveform(
                timings.toLongArray(),
                amplitudes.toIntArray(),
                -1,
            )
            vibrateWithAttributes(effect)
        } else {
            val timings = ArrayList<Long>(chunk.events.size * 2)
            for (event in chunk.events) {
                timings.add(event.pauseBeforeMs.toLong().coerceAtLeast(0L))
                timings.add(event.fallbackPulseMs)
            }
            val effect = VibrationEffect.createWaveform(timings.toLongArray(), -1)
            vibrateWithAttributes(effect)
        }
    }

    override fun startDryerSteadyBuzz() {
        if (!hardwareInfo.hasVibrator) return
        val effect = if (hardwareInfo.hasAmplitudeControl) {
            VibrationEffect.createWaveform(
                longArrayOf(HapticMapper.DRYER_CONTINUOUS_STEP_MS),
                intArrayOf(HapticMapper.DRYER_AMPLITUDE),
                0,
            )
        } else {
            VibrationEffect.createWaveform(
                longArrayOf(0L, HapticMapper.DRYER_CONTINUOUS_STEP_MS),
                1,
            )
        }
        vibrateWithAttributes(effect)
    }

    override fun playHoldContinuous(intensity: Float) {
        if (!hardwareInfo.hasVibrator) return
        val clamped = intensity.coerceIn(0f, 1f)
        if (clamped < 0.02f) {
            cancel()
            return
        }
        val effect = if (hardwareInfo.hasAmplitudeControl) {
            val amp = HapticMapper.toHapticAmplitude(clamped)
            if (amp <= 0) {
                cancel()
                return
            }
            VibrationEffect.createWaveform(
                longArrayOf(HapticMapper.DRYER_CONTINUOUS_STEP_MS),
                intArrayOf(amp),
                0,
            )
        } else {
            VibrationEffect.createWaveform(
                longArrayOf(0L, HapticMapper.DRYER_CONTINUOUS_STEP_MS),
                1,
            )
        }
        vibrateWithAttributes(effect)
    }

    override fun playManualPulse(
        onMs: Long,
        offMs: Long,
        repeat: Boolean,
        intensity: Float,
    ) {
        if (!hardwareInfo.hasVibrator) return
        val safeOn = onMs.coerceIn(20L, 5000L)
        val safeOff = offMs.coerceIn(0L, 5000L)
        val clamped = intensity.coerceIn(0f, 1f)

        if (hardwareInfo.hasAmplitudeControl) {
            if (!repeat && hardwareInfo.supportsEnvelopeEffects && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                val envelope = buildSinglePulseEnvelope(safeOn, clamped)
                if (envelope != null) {
                    vibrateWithAttributes(envelope)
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
            vibrateWithAttributes(effect)
        } else {
            if (clamped < 0.05f) {
                cancel()
                return
            }
            val gap = if (repeat) safeOff.coerceAtLeast(20L) else safeOff
            val timings = longArrayOf(0L, safeOn, gap, 0L)
            val effect = VibrationEffect.createWaveform(timings, if (repeat) 0 else -1)
            vibrateWithAttributes(effect)
        }
    }

    override fun cancel() {
        vibrator.cancel()
    }

    private fun resolvePrimitiveId(kind: WasherTapKind): Int = when (kind) {
        WasherTapKind.LOW_TICK -> when {
            supportsLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            supportsTick -> VibrationEffect.Composition.PRIMITIVE_TICK
            else -> VibrationEffect.Composition.PRIMITIVE_CLICK
        }
        WasherTapKind.TICK -> when {
            supportsTick -> VibrationEffect.Composition.PRIMITIVE_TICK
            supportsLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            else -> VibrationEffect.Composition.PRIMITIVE_CLICK
        }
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

    /**
     * Uses USAGE_ALARM so foreground demo playback runs at full unattenuated system scale
     * on devices where Media vibration is set below High, while all vibration is canceled
     * in MainActivity.onStop().
     */
    private fun vibrateWithAttributes(effect: VibrationEffect) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vibrator.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, attrs)
        }
    }
}
