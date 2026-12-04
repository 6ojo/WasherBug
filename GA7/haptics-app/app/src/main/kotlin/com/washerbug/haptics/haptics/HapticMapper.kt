package com.washerbug.haptics.haptics

import com.washerbug.haptics.data.VibrationTrace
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

/**
 * A single vertex in the scrolling vibration chart window, positioned by its true
 * trace timestamp relative to the window bounds so the curve translates rigidly left.
 */
data class ChartPoint(
    val xFraction: Float,
    val xMg: Double,
    val yMg: Double,
    val zMg: Double,
    val totalMg: Double,
)

enum class WasherTapKind(val nominalDurationMs: Long) {
    TICK(5L),
    LOW_TICK(12L),
}

data class WasherTapEvent(
    val pauseBeforeMs: Int,
    val scale: Float,
    val kind: WasherTapKind,
    val fallbackPulseMs: Long,
    val fallbackAmplitude: Int,
)

data class WasherTapChunk(
    val events: List<WasherTapEvent>,
    val nextDispatchDelayMs: Long,
)

object HapticMapper {
    const val DEFAULT_WINDOW_SECONDS: Double = 30.0
    const val WASHER_CHUNK_TARGET_MS: Long = 1000L
    const val WASHER_MIN_TAPS_PER_SEC: Double = 2.0
    const val WASHER_MAX_TAPS_PER_SEC: Double = 7.5
    const val WASHER_MIN_PRIMITIVE_SCALE: Float = 0.22f
    const val WASHER_MAX_PRIMITIVE_SCALE: Float = 0.55f
    const val DRYER_CONTINUOUS_STEP_MS: Long = 60_000L
    const val DRYER_AMPLITUDE: Int = 255

    private const val SILENCE_THRESHOLD: Float = 0.015f
    private const val MIN_ACTIVE_AMPLITUDE: Int = 20
    private const val FALLBACK_MIN_PULSE_MS: Long = 12L
    private const val FALLBACK_MAX_PULSE_MS: Long = 18L
    private const val FALLBACK_MIN_AMPLITUDE: Int = 42
    private const val FALLBACK_MAX_AMPLITUDE: Int = 115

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
     * Builds the visible chart window ending at [currentTraceSec] using exact logged sample
     * coordinates plus interpolated edge points at windowStart (x=0) and the playhead (x=1).
     * Because interior samples stay at their true trace times, peaks translate rigidly left
     * without clipping or wobbling as the playhead advances across frames or wraps the loop.
     */
    fun buildHistoryWindow(
        trace: VibrationTrace,
        currentTraceSec: Double,
        windowSeconds: Double = DEFAULT_WINDOW_SECONDS,
    ): List<ChartPoint> {
        require(trace.samples.isNotEmpty()) { "Trace ${trace.id} has no samples" }
        val safeWindow = windowSeconds.coerceAtLeast(1e-3)
        val samples = trace.samples
        if (samples.size == 1) {
            val s = samples[0]
            return listOf(
                ChartPoint(0f, s.x, s.y, s.z, s.total),
                ChartPoint(1f, s.x, s.y, s.z, s.total),
            )
        }

        val duration = trace.durationSeconds.takeIf { it > 0.0 }
            ?: samples.last().t.takeIf { it > 0.0 }
            ?: 1.0
        val windowEnd = ((currentTraceSec % duration) + duration) % duration
        val windowStart = windowEnd - safeWindow

        val points = ArrayList<ChartPoint>(48)

        // Exact intersection with the left edge so the line doesn't pop in/out
        val leftEdge = sampleAt(trace, windowStart)
        points.add(
            ChartPoint(
                xFraction = 0f,
                xMg = leftEdge.xMg,
                yMg = leftEdge.yMg,
                zMg = leftEdge.zMg,
                totalMg = leftEdge.totalMg,
            ),
        )

        // All logged samples strictly inside (windowStart, windowEnd), across any loop wrap
        val kStart = floor(windowStart / duration).toInt()
        val kEnd = floor(windowEnd / duration).toInt()
        val eps = 1e-6
        for (k in kStart..kEnd) {
            val cycleOffset = k * duration
            for (s in samples) {
                val unwrappedTime = cycleOffset + s.t
                if (unwrappedTime > windowStart + eps && unwrappedTime < windowEnd - eps) {
                    val xFrac = ((unwrappedTime - windowStart) / safeWindow).toFloat().coerceIn(0f, 1f)
                    points.add(
                        ChartPoint(
                            xFraction = xFrac,
                            xMg = s.x,
                            yMg = s.y,
                            zMg = s.z,
                            totalMg = s.total,
                        ),
                    )
                }
            }
        }

        // Interpolated live point at the right-edge playhead
        val rightEdge = sampleAt(trace, windowEnd)
        points.add(
            ChartPoint(
                xFraction = 1f,
                xMg = rightEdge.xMg,
                yMg = rightEdge.yMg,
                zMg = rightEdge.zMg,
                totalMg = rightEdge.totalMg,
            ),
        )

        return points
    }

    /**
     * Maps normalized washer intensity [0f, 1f] to discrete tap rate (2.0..7.5 taps/s).
     */
    fun washerTapRateHz(normalized: Float): Double {
        val clamped = normalized.coerceIn(0f, 1f).toDouble()
        return WASHER_MIN_TAPS_PER_SEC + clamped * (WASHER_MAX_TAPS_PER_SEC - WASHER_MIN_TAPS_PER_SEC)
    }

    /**
     * Maps normalized washer intensity [0f, 1f] to light haptic primitive scale (0.22..0.55).
     */
    fun washerTapScale(normalized: Float): Float {
        val clamped = normalized.coerceIn(0f, 1f)
        return WASHER_MIN_PRIMITIVE_SCALE + clamped * (WASHER_MAX_PRIMITIVE_SCALE - WASHER_MIN_PRIMITIVE_SCALE)
    }

    /**
     * Builds a ~1 s sequence of discrete light haptic taps driven by the logged washer trace.
     * Higher total mg increases tap frequency (2.0..7.5 taps/s) and primitive scale (0.22..0.55)
     * while preserving clear silent gaps between taps so it never blurs into a buzz.
     */
    fun buildWasherTapChunk(
        trace: VibrationTrace,
        startTraceSeconds: Double,
        speedMultiplier: Int,
        chunkTargetMs: Long = WASHER_CHUNK_TARGET_MS,
    ): WasherTapChunk {
        val speed = speedMultiplier.coerceAtLeast(1)
        val safeTarget = chunkTargetMs.coerceAtLeast(250L)
        val events = ArrayList<WasherTapEvent>(10)

        var cursorMs = 0L
        var prevTapDurationMs = 0L

        while (cursorMs < safeTarget) {
            val traceSec = startTraceSeconds + (cursorMs / 1000.0) * speed.toDouble()
            val n = sampleAt(trace, traceSec).normalized
            val rateHz = washerTapRateHz(n)
            val intervalMs = (1000.0 / rateHz).roundToLong().coerceIn(125L, 500L)
            val scale = washerTapScale(n)
            val kind = if (n >= 0.45f) WasherTapKind.LOW_TICK else WasherTapKind.TICK
            val fallbackPulseMs = (FALLBACK_MIN_PULSE_MS + n * (FALLBACK_MAX_PULSE_MS - FALLBACK_MIN_PULSE_MS))
                .roundToLong()
                .coerceIn(FALLBACK_MIN_PULSE_MS, FALLBACK_MAX_PULSE_MS)
            val fallbackAmp = (FALLBACK_MIN_AMPLITUDE + n * (FALLBACK_MAX_AMPLITUDE - FALLBACK_MIN_AMPLITUDE))
                .roundToInt()
                .coerceIn(FALLBACK_MIN_AMPLITUDE, FALLBACK_MAX_AMPLITUDE)

            val pauseBeforeMs = if (events.isEmpty()) {
                0
            } else {
                (cursorMs - prevTapDurationMs).coerceAtLeast(80L).toInt()
            }
            events.add(
                WasherTapEvent(
                    pauseBeforeMs = pauseBeforeMs,
                    scale = scale,
                    kind = kind,
                    fallbackPulseMs = fallbackPulseMs,
                    fallbackAmplitude = fallbackAmp,
                ),
            )
            prevTapDurationMs = cursorMs + kind.nominalDurationMs
            cursorMs += intervalMs
        }

        val nextDelayMs = cursorMs.coerceAtLeast(250L)
        return WasherTapChunk(
            events = events,
            nextDispatchDelayMs = nextDelayMs,
        )
    }

    /**
     * Maps normalized [0f, 1f] intensity to Android VibrationEffect amplitude [0, 255]
     * for Manual amplitude-controlled playback.
     */
    fun toHapticAmplitude(normalized: Float): Int {
        val clamped = normalized.coerceIn(0f, 1f)
        if (clamped < SILENCE_THRESHOLD) return 0
        val scaled = MIN_ACTIVE_AMPLITUDE + (clamped * (255 - MIN_ACTIVE_AMPLITUDE))
        return scaled.roundToInt().coerceIn(1, 255)
    }

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t
}
