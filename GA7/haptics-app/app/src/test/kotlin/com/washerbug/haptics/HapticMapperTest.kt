package com.washerbug.haptics

import com.washerbug.haptics.data.VibrationSample
import com.washerbug.haptics.data.VibrationTrace
import com.washerbug.haptics.haptics.HapticMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HapticMapperTest {

    private val testTrace = VibrationTrace(
        id = "test",
        title = "Test",
        phase = "Wash agitation",
        sourceFile = "test.txt",
        sourceLabel = "Test log",
        startTimestamp = "11:27:43",
        endTimestamp = "11:27:45",
        durationSeconds = 2.0,
        sampleCount = 3,
        sampleRateHz = 1.0,
        minTotalMg = 5.0,
        maxTotalMg = 25.0,
        samples = listOf(
            VibrationSample(0.0, "11:27:43", 2.0, 3.0, 4.0, 5.0, "washing"),
            VibrationSample(1.0, "11:27:44", 10.0, 15.0, 10.0, 25.0, "washing"),
            VibrationSample(2.0, "11:27:45", 6.0, 9.0, 7.0, 15.0, "washing"),
        ),
    )

    @Test
    fun normalize_mapsMinToZeroAndMaxToOne() {
        assertEquals(0f, HapticMapper.normalize(5.0, 5.0, 25.0), 1e-5f)
        assertEquals(0.5f, HapticMapper.normalize(15.0, 5.0, 25.0), 1e-5f)
        assertEquals(1f, HapticMapper.normalize(25.0, 5.0, 25.0), 1e-5f)
        assertEquals(0f, HapticMapper.normalize(1.0, 5.0, 25.0), 1e-5f)
        assertEquals(1f, HapticMapper.normalize(99.0, 5.0, 25.0), 1e-5f)
    }

    @Test
    fun sampleAt_interpolatesLinearlyBetween1HzSamplesAndWraps() {
        val mid = HapticMapper.sampleAt(testTrace, 0.5)
        assertEquals(15.0, mid.totalMg, 1e-4)
        assertEquals(6.0, mid.xMg, 1e-4)
        assertEquals(0.5f, mid.normalized, 1e-4f)
        assertEquals("washing", mid.label)

        // Wrap around duration (2.5 s -> 0.5 s)
        val wrapped = HapticMapper.sampleAt(testTrace, 2.5)
        assertEquals(mid.totalMg, wrapped.totalMg, 1e-4)
    }

    @Test
    fun toHapticAmplitude_isMonotonicAndClamped() {
        assertEquals(0, HapticMapper.toHapticAmplitude(0f))
        assertEquals(255, HapticMapper.toHapticAmplitude(1f))
        val low = HapticMapper.toHapticAmplitude(0.1f)
        val mid = HapticMapper.toHapticAmplitude(0.5f)
        val high = HapticMapper.toHapticAmplitude(0.9f)
        assertTrue(low in 1 until mid)
        assertTrue(mid in (low + 1) until high)
        assertTrue(high in (mid + 1) until 255)
    }

    @Test
    fun buildLoopHapticWaveform_uses50msStepsAndScalesWithSpeed() {
        val x1 = HapticMapper.buildLoopHapticWaveform(testTrace, 0.0, speedMultiplier = 1)
        val x2 = HapticMapper.buildLoopHapticWaveform(testTrace, 0.0, speedMultiplier = 2)
        assertEquals(40, x1.timings.size)
        assertEquals(20, x2.timings.size)
        assertEquals(x1.timings.size, x1.amplitudes.size)
        assertTrue(x1.timings.all { it == 50L })
        assertEquals(0, x1.amplitudes.first())
        assertTrue(x1.amplitudes.max() == 255)
    }

    @Test
    fun buildBuzzerPwmFromIntensities_producesEvenPairsWithExactTotalDuration() {
        val intensities = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        val buzzer = HapticMapper.buildBuzzerPwmFromIntensities(intensities, stepMs = 50L)
        assertEquals(0, buzzer.timings.size % 2)
        assertEquals(250L, buzzer.timings.sum())
        assertTrue(buzzer.timings.all { it >= 0L })
    }

    @Test
    fun buildHoldBuzzerTimings_conveysIntensityViaDutyCycle() {
        val off = HapticMapper.buildHoldBuzzerTimings(0f)
        val mid = HapticMapper.buildHoldBuzzerTimings(0.5f)
        val full = HapticMapper.buildHoldBuzzerTimings(1f)
        assertEquals(0L, off[1])
        assertEquals(25L, mid[0])
        assertEquals(25L, mid[1])
        assertEquals(0L, full[0])
        assertEquals(50L, full[1])
    }

    @Test
    fun buildChunks_keepShortHalSafeDurations() {
        val hapticChunk = HapticMapper.buildHapticChunk(testTrace, 0.0, speedMultiplier = 1)
        assertEquals(22, hapticChunk.timings.size)
        assertEquals(1100L, hapticChunk.timings.sum())

        val buzzerChunk = HapticMapper.buildBuzzerChunk(testTrace, 0.5, speedMultiplier = 1)
        assertEquals(0, buzzerChunk.timings.size % 2)
        assertEquals(1000L, buzzerChunk.timings.sum())
    }
}
