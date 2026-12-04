package com.washerbug.haptics.haptics

import com.washerbug.haptics.data.VibrationTrace
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class InterpolatedReading(
    val traceSeconds: Double,
    val timestamp: String,
    val xMg: Double,
    val yMg: Double,
    val zMg: Double,
    val totalMg: Double,
    val normalized: Float,
    val label: String,
)

data class HapticWaveform(
    val timings: LongArray,
    val amplitudes: IntArray,
)

data class BuzzerWaveform(
    val timings: LongArray,
)

object HapticMapper {
    const val DEFAULT_STEP_MS: Long = 50L
    const val MIN_BUZZER_PULSE_MS: Long = 8L
    private const val SILENCE_THRESHOLD: Float = 0.015f
    private const val MIN_ACTIVE_AMPLITUDE: Int = 20

    /**
     * Normalizes a sample's total_mg to [0f, 1f] using the trace's min and max bounds.
     * Quietest sample maps to 0f; strongest maps to 1f.
     */
    fun normalize(totalMg: Double, minMg: Double, maxMg: Double): Float {
        val span = maxMg - minMg
        if (span <= 1e-6) return 0f
        return ((totalMg - minMg) / span).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Linearly interpolates x, y, z, total mg and normalized intensity between the 1 Hz
     * logged samples, wrapping smoothly at the end of the trace.
     */
    fun sampleAt(trace: VibrationTrace, elapsedTraceSeconds: Double): InterpolatedReading {
        require(trace.samples.isNotEmpty()) { "Trace ${trace.id} has no samples" }
        val samples = trace.samples
        if (samples.size == 1) {
            val s = samples[0]
            return InterpolatedReading(
                traceSeconds = 0.0,
                timestamp = s.timestamp,
                xMg = s.x,
                yMg = s.y,
                zMg = s.z,
                totalMg = s.total,
                normalized = normalize(s.total, trace.minTotalMg, trace.maxTotalMg),
                label = s.label,
            )
        }

        val duration = trace.durationSeconds.takeIf { it > 0.0 } ?: samples.last().t
        val wrapped = ((elapsedTraceSeconds % duration) + duration) % duration

        // Binary search for the right bracket [idx, idx + 1]
        var lo = 0
        var hi = samples.lastIndex
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (samples[mid].t <= wrapped) lo = mid else hi = mid
        }

        val a = samples[lo]
        val b = samples[hi]
        val dt = (b.t - a.t).coerceAtLeast(1e-6)
        val frac = ((wrapped - a.t) / dt).coerceIn(0.0, 1.0)

        val x = lerp(a.x, b.x, frac)
        val y = lerp(a.y, b.y, frac)
        val z = lerp(a.z, b.z, frac)
        val total = lerp(a.total, b.total, frac)
        val normalized = normalize(total, trace.minTotalMg, trace.maxTotalMg)

        val activeSample = if (frac < 0.5) a else b
        return InterpolatedReading(
            traceSeconds = wrapped,
            timestamp = activeSample.timestamp,
            xMg = x,
            yMg = y,
            zMg = z,
            totalMg = total,
            normalized = normalized,
            label = activeSample.label,
        )
    }

    /**
     * Maps normalized [0f, 1f] intensity to Android VibrationEffect amplitude [0, 255].
     * Near-zero values map to 0 (motor off); active values ramp smoothly from
     * MIN_ACTIVE_AMPLITUDE..255 so quiet fluctuations remain tactile on an LRA.
     */
    fun toHapticAmplitude(normalized: Float): Int {
        val clamped = normalized.coerceIn(0f, 1f)
        if (clamped < SILENCE_THRESHOLD) return 0
        val scaled = MIN_ACTIVE_AMPLITUDE + (clamped * (255 - MIN_ACTIVE_AMPLITUDE))
        return scaled.roundToInt().coerceIn(1, 255)
    }

    /**
     * Builds a short 50 ms interpolated haptic chunk (default 22 steps = 1100 ms) starting at
     * [startTraceSeconds] for `VibrationEffect.createWaveform(timings, amplitudes, -1)`.
     * Short chunks stay well within Android Vibrator HAL maximum single-segment duration limits.
     */
    fun buildHapticChunk(
        trace: VibrationTrace,
        startTraceSeconds: Double,
        speedMultiplier: Int,
        stepMs: Long = DEFAULT_STEP_MS,
        steps: Int = 22,
    ): HapticWaveform {
        val intensities = sampleChunkIntensities(trace, startTraceSeconds, speedMultiplier, stepMs, steps)
        val timings = LongArray(intensities.size) { stepMs }
        val amplitudes = IntArray(intensities.size) { i -> toHapticAmplitude(intensities[i]) }
        return HapticWaveform(timings = timings, amplitudes = amplitudes)
    }

    /**
     * Builds a short on/off PWM buzzer chunk (default 20 steps = 1000 ms) starting at
     * [startTraceSeconds] for `VibrationEffect.createWaveform(timings, -1)`.
     */
    fun buildBuzzerChunk(
        trace: VibrationTrace,
        startTraceSeconds: Double,
        speedMultiplier: Int,
        stepMs: Long = DEFAULT_STEP_MS,
        steps: Int = 20,
    ): BuzzerWaveform {
        val intensities = sampleChunkIntensities(trace, startTraceSeconds, speedMultiplier, stepMs, steps)
        return buildBuzzerPwmFromIntensities(intensities, stepMs)
    }

    /**
     * Builds a full-loop 50 ms interpolated haptic waveform starting at [startTraceSeconds].
     */
    fun buildLoopHapticWaveform(
        trace: VibrationTrace,
        startTraceSeconds: Double,
        speedMultiplier: Int,
        stepMs: Long = DEFAULT_STEP_MS,
    ): HapticWaveform {
        val intensities = sampleLoopIntensities(trace, startTraceSeconds, speedMultiplier, stepMs)
        val timings = LongArray(intensities.size) { stepMs }
        val amplitudes = IntArray(intensities.size) { i -> toHapticAmplitude(intensities[i]) }
        return HapticWaveform(timings = timings, amplitudes = amplitudes)
    }

    /**
     * Builds a full-loop on/off PWM buzzer waveform starting at [startTraceSeconds],
     * using timings only (even indices = off ms, odd indices = on ms) for
     * `VibrationEffect.createWaveform(timings, 0)`.
     */
    fun buildLoopBuzzerWaveform(
        trace: VibrationTrace,
        startTraceSeconds: Double,
        speedMultiplier: Int,
        stepMs: Long = DEFAULT_STEP_MS,
    ): BuzzerWaveform {
        val intensities = sampleLoopIntensities(trace, startTraceSeconds, speedMultiplier, stepMs)
        return buildBuzzerPwmFromIntensities(intensities, stepMs)
    }

    /**
     * Converts a sequence of normalized intensities [0..1] into alternating [off, on, off, on...]
     * millisecond durations with no amplitude control (plain pager/buzzer PWM).
     */
    fun buildBuzzerPwmFromIntensities(
        intensities: FloatArray,
        stepMs: Long = DEFAULT_STEP_MS,
    ): BuzzerWaveform {
        if (intensities.isEmpty()) {
            return BuzzerWaveform(longArrayOf(stepMs, 0L))
        }
        val out = ArrayList<Long>(intensities.size * 2)
        for (raw in intensities) {
            val p = raw.coerceIn(0f, 1f)
            val onMs: Long
            val offMs: Long
            when {
                p < 0.05f -> {
                    onMs = 0L
                    offMs = stepMs
                }
                p > 0.95f -> {
                    onMs = stepMs
                    offMs = 0L
                }
                else -> {
                    val computedOn = (p * stepMs).roundToLong()
                        .coerceIn(MIN_BUZZER_PULSE_MS, stepMs - MIN_BUZZER_PULSE_MS)
                    onMs = computedOn
                    offMs = stepMs - computedOn
                }
            }
            appendOffOnPair(out, offMs, onMs)
        }
        // Guarantee even length [off, on, ...] with at least one pair
        if (out.isEmpty()) {
            out.add(stepMs)
            out.add(0L)
        } else if (out.size % 2 != 0) {
            out.add(0L)
        }
        return BuzzerWaveform(out.toLongArray())
    }

    /**
     * Builds a short looping on/off timing array for continuous manual buzzer hold at [intensity].
     */
    fun buildHoldBuzzerTimings(
        intensity: Float,
        periodMs: Long = DEFAULT_STEP_MS,
    ): LongArray {
        val p = intensity.coerceIn(0f, 1f)
        if (p < 0.05f) return longArrayOf(periodMs, 0L)
        if (p > 0.95f) return longArrayOf(0L, periodMs)
        val onMs = (p * periodMs).roundToLong()
            .coerceIn(MIN_BUZZER_PULSE_MS, periodMs - MIN_BUZZER_PULSE_MS)
        val offMs = periodMs - onMs
        return longArrayOf(offMs, onMs)
    }

    /**
     * Builds a buzzer PWM pulse pattern: [onMs] modulated at [intensity]'s duty cycle,
     * followed by [offMs] silence.
     */
    fun buildManualBuzzerPulseTimings(
        onMs: Long,
        offMs: Long,
        intensity: Float,
        stepMs: Long = DEFAULT_STEP_MS,
    ): LongArray {
        val safeOn = onMs.coerceAtLeast(20L)
        val safeOff = offMs.coerceAtLeast(0L)
        val p = intensity.coerceIn(0f, 1f)
        if (p < 0.05f) return longArrayOf(safeOn + safeOff, 0L)
        if (p > 0.95f) return longArrayOf(0L, safeOn, safeOff, 0L)

        val steps = ceil(safeOn.toDouble() / stepMs.toDouble()).toInt().coerceAtLeast(1)
        val out = ArrayList<Long>(steps * 2 + 2)
        var remaining = safeOn
        for (i in 0 until steps) {
            val slice = minOf(stepMs, remaining)
            remaining -= slice
            val sliceOn = (p * slice).roundToLong()
                .coerceIn(minOf(MIN_BUZZER_PULSE_MS, slice), slice)
            val sliceOff = (slice - sliceOn).coerceAtLeast(0L)
            appendOffOnPair(out, sliceOff, sliceOn)
        }
        if (safeOff > 0L) {
            appendOffOnPair(out, safeOff, 0L)
        }
        if (out.size % 2 != 0) {
            out.add(0L)
        }
        return out.toLongArray()
    }

    private fun sampleChunkIntensities(
        trace: VibrationTrace,
        startTraceSeconds: Double,
        speedMultiplier: Int,
        stepMs: Long,
        steps: Int,
    ): FloatArray {
        val speed = speedMultiplier.coerceAtLeast(1)
        val count = steps.coerceAtLeast(1)
        val traceStepSec = (stepMs.toDouble() / 1000.0) * speed.toDouble()
        return FloatArray(count) { idx ->
            sampleAt(trace, startTraceSeconds + idx * traceStepSec).normalized
        }
    }

    private fun sampleLoopIntensities(
        trace: VibrationTrace,
        startTraceSeconds: Double,
        speedMultiplier: Int,
        stepMs: Long,
    ): FloatArray {
        val speed = speedMultiplier.coerceAtLeast(1)
        val duration = trace.durationSeconds.takeIf { it > 0.0 } ?: 1.0
        val playbackDurationMs = (duration * 1000.0) / speed.toDouble()
        val steps = floor(playbackDurationMs / stepMs.toDouble()).toInt().coerceAtLeast(2)
        val traceStepSec = (stepMs.toDouble() / 1000.0) * speed.toDouble()
        return FloatArray(steps) { idx ->
            sampleAt(trace, startTraceSeconds + idx * traceStepSec).normalized
        }
    }

    private fun appendOffOnPair(out: MutableList<Long>, offMs: Long, onMs: Long) {
        if (out.isEmpty()) {
            out.add(offMs)
            out.add(onMs)
            return
        }
        // Merge consecutive ON durations when intervening OFF is 0
        if (offMs == 0L) {
            val lastIdx = out.lastIndex
            out[lastIdx] = out[lastIdx] + onMs
        } else if (onMs == 0L && out[out.lastIndex] == 0L) {
            // Previous ON was 0, merge into previous OFF
            val prevOffIdx = out.lastIndex - 1
            out[prevOffIdx] = out[prevOffIdx] + offMs
        } else {
            out.add(offMs)
            out.add(onMs)
        }
    }

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t
}
