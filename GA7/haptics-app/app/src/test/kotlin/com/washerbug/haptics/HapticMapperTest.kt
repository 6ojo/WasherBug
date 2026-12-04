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

    private val tenSecondTrace = VibrationTrace(
        id = "washer_10s",
        title = "Washer",
        phase = "Wash agitation",
        sourceFile = "washer.txt",
        sourceLabel = "GA5 test 1",
        startTimestamp = "11:27:43",
        endTimestamp = "11:27:53",
        durationSeconds = 10.0,
        sampleCount = 11,
        sampleRateHz = 1.0,
        minTotalMg = 5.0,
        maxTotalMg = 22.0,
        samples = listOf(
            VibrationSample(0.0, "11:27:43", 4.0, 8.0, 6.0, 16.0, "washing"),
            VibrationSample(1.0, "11:27:44", 5.0, 9.0, 7.0, 18.0, "washing"),
            VibrationSample(2.0, "11:27:45", 8.0, 14.0, 10.0, 22.0, "washing"), // sharp peak
            VibrationSample(3.0, "11:27:46", 4.0, 7.0, 5.0, 12.0, "washing"),
            VibrationSample(4.0, "11:27:47", 2.0, 3.0, 2.0, 5.0, "washing"),   // sharp minimum
            VibrationSample(5.0, "11:27:48", 6.0, 10.0, 8.0, 19.5, "washing"),
            VibrationSample(6.0, "11:27:49", 3.0, 6.0, 5.0, 10.0, "washing"),
            VibrationSample(7.0, "11:27:50", 2.0, 4.0, 3.0, 6.0, "washing"),
            VibrationSample(8.0, "11:27:51", 2.0, 4.0, 3.0, 6.5, "washing"),
            VibrationSample(9.0, "11:27:52", 2.0, 4.0, 3.0, 5.5, "washing"),
            VibrationSample(10.0, "11:27:53", 2.5, 4.5, 3.0, 7.0, "washing"),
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
    fun washerTapMapping_staysLightAndWithin2To8TapsPerSecond() {
        val lowRate = HapticMapper.washerTapRateHz(0f)
        val highRate = HapticMapper.washerTapRateHz(1f)
        assertTrue(lowRate >= 2.0 && lowRate <= 8.0)
        assertTrue(highRate >= 2.0 && highRate <= 8.0)
        assertTrue(highRate > lowRate)

        val lowScale = HapticMapper.washerTapScale(0f)
        val highScale = HapticMapper.washerTapScale(1f)
        assertTrue(lowScale in 0.2f..0.6f)
        assertTrue(highScale in 0.2f..0.6f)
        assertTrue(highScale > lowScale)
    }

    @Test
    fun buildWasherTapChunk_scalesRateAndStrengthFromTraceWithClearGaps() {
        val strongChunk = HapticMapper.buildWasherTapChunk(
            trace = tenSecondTrace,
            startTraceSeconds = 1.5, // around 18..22 mg peak
            speedMultiplier = 1,
            chunkTargetMs = 1000L,
        )
        val quietChunk = HapticMapper.buildWasherTapChunk(
            trace = tenSecondTrace,
            startTraceSeconds = 7.0, // around 5.5..6.5 mg quiet stretch
            speedMultiplier = 1,
            chunkTargetMs = 1000L,
        )

        assertTrue("Strong stretch should tap faster than quiet stretch", strongChunk.events.size > quietChunk.events.size)
        assertTrue(
            "Strong stretch should use higher average scale than quiet stretch",
            strongChunk.events.map { it.scale }.average() > quietChunk.events.map { it.scale }.average(),
        )

        for (chunk in listOf(strongChunk, quietChunk)) {
            assertTrue(chunk.events.size in 2..8)
            assertEquals(0, chunk.events.first().pauseBeforeMs)
            assertTrue(chunk.events.drop(1).all { it.pauseBeforeMs >= 80 })
            assertTrue(chunk.events.all { it.scale in 0.2f..0.6f })
            assertTrue(chunk.events.all { it.fallbackPulseMs in 10L..20L })
            assertTrue(chunk.events.all { it.fallbackAmplitude in 30..130 })
            assertTrue(chunk.nextDispatchDelayMs >= 1000L)
        }
    }

    @Test
    fun buildHistoryWindow_translatesRigidlyWithoutPeakWobble() {
        val windowLen = 6.0
        val t1 = 6.13
        val t2 = 6.47
        val t3 = 6.89

        val w1 = HapticMapper.buildHistoryWindow(tenSecondTrace, t1, windowSeconds = windowLen)
        val w2 = HapticMapper.buildHistoryWindow(tenSecondTrace, t2, windowSeconds = windowLen)
        val w3 = HapticMapper.buildHistoryWindow(tenSecondTrace, t3, windowSeconds = windowLen)

        // Edges are pinned to x = 0 and x = 1
        for (w in listOf(w1, w2, w3)) {
            assertEquals(0f, w.first().xFraction, 1e-6f)
            assertEquals(1f, w.last().xFraction, 1e-6f)
        }

        // Peak at t=2.0 (total=22.0) and minimum at t=4.0 (total=5.0) are in all 3 windows
        // and must retain their exact heights with rigid x-shifts (-dt / windowLen).
        val peak1 = w1.single { it.totalMg == 22.0 }
        val peak2 = w2.single { it.totalMg == 22.0 }
        val peak3 = w3.single { it.totalMg == 22.0 }
        assertEquals((2.0 - (t1 - windowLen)) / windowLen, peak1.xFraction.toDouble(), 1e-5)
        assertEquals((2.0 - (t2 - windowLen)) / windowLen, peak2.xFraction.toDouble(), 1e-5)
        assertEquals((2.0 - (t3 - windowLen)) / windowLen, peak3.xFraction.toDouble(), 1e-5)

        val min1 = w1.single { it.totalMg == 5.0 }
        val min2 = w2.single { it.totalMg == 5.0 }
        assertEquals((t2 - t1) / windowLen, (min1.xFraction - min2.xFraction).toDouble(), 1e-5)
    }

    @Test
    fun buildHistoryWindow_continuesAcrossLoopWrap() {
        val windowLen = 5.0
        // Playhead at t = 1.5 s wraps back into [6.5, 10.0] of the previous loop cycle
        val w = HapticMapper.buildHistoryWindow(tenSecondTrace, 1.5, windowSeconds = windowLen)

        assertEquals(0f, w.first().xFraction, 1e-6f)
        assertEquals(1f, w.last().xFraction, 1e-6f)

        // Samples from the end of previous loop (t=7,8,9,10) and start of current loop (t=0,1)
        // must appear in non-decreasing xFraction order
        for (i in 1 until w.size) {
            assertTrue("xFraction must be non-decreasing", w[i].xFraction >= w[i - 1].xFraction)
        }
        // Sample at t=9.0 (5.5 mg) is at unwrapped -1.0, windowStart = -3.5 -> x = 2.5 / 5.0 = 0.5
        val wrappedSample = w.single { it.totalMg == 5.5 }
        assertEquals(0.5f, wrappedSample.xFraction, 1e-5f)
        // Sample at t=1.0 (18.0 mg) is at x = (1.0 - (-3.5)) / 5.0 = 0.9
        val currentLoopSample = w.single { it.totalMg == 18.0 }
        assertEquals(0.9f, currentLoopSample.xFraction, 1e-5f)
    }
}
