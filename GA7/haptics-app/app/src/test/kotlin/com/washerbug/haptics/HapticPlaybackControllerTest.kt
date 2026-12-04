package com.washerbug.haptics

import com.washerbug.haptics.data.MachineType
import com.washerbug.haptics.data.TraceRepository
import com.washerbug.haptics.data.VibrationSample
import com.washerbug.haptics.data.VibrationTrace
import com.washerbug.haptics.haptics.HapticPlaybackController
import com.washerbug.haptics.haptics.HardwareHapticsInfo
import com.washerbug.haptics.haptics.SpeedOption
import com.washerbug.haptics.haptics.VibrationOutput
import com.washerbug.haptics.haptics.WasherTapChunk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeTraceRepository : TraceRepository {
    private fun makeTrace(id: String, label: String) = VibrationTrace(
        id = id,
        title = id.replaceFirstChar { it.uppercase() },
        phase = label,
        sourceFile = "fake.txt",
        sourceLabel = "Fake log",
        startTimestamp = "11:27:43",
        endTimestamp = "11:27:45",
        durationSeconds = 2.0,
        sampleCount = 3,
        sampleRateHz = 1.0,
        minTotalMg = 5.0,
        maxTotalMg = 20.0,
        samples = listOf(
            VibrationSample(0.0, "11:27:43", 3.0, 3.0, 3.0, 5.0, label),
            VibrationSample(1.0, "11:27:44", 10.0, 10.0, 10.0, 20.0, label),
            VibrationSample(2.0, "11:27:45", 6.0, 6.0, 6.0, 12.0, label),
        ),
    )

    override fun getTrace(type: MachineType): VibrationTrace = when (type) {
        MachineType.WASHER -> makeTrace("washer", "washing")
        MachineType.DRYER -> makeTrace("dryer", "drying")
    }
}

private class FakeVibrationOutput : VibrationOutput {
    override val hardwareInfo = HardwareHapticsInfo(
        hasVibrator = true,
        hasAmplitudeControl = true,
        supportsCompositionPrimitives = true,
        supportsEnvelopeEffects = true,
        deviceLabel = "Test Device",
    )

    val washerTapChunks = mutableListOf<WasherTapChunk>()
    var dryerSteadyBuzzStarts = 0
    val holdCalls = mutableListOf<Float>()
    val pulseCalls = mutableListOf<Triple<Long, Long, Float>>()
    var cancelCount = 0

    override fun playWasherTapChunk(chunk: WasherTapChunk) {
        washerTapChunks.add(chunk)
    }

    override fun startDryerSteadyBuzz() {
        dryerSteadyBuzzStarts++
    }

    override fun playHoldContinuous(intensity: Float) {
        holdCalls.add(intensity)
    }

    override fun playManualPulse(
        onMs: Long,
        offMs: Long,
        repeat: Boolean,
        intensity: Float,
    ) {
        pulseCalls.add(Triple(onMs, offMs, intensity))
    }

    override fun cancel() {
        cancelCount++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HapticPlaybackControllerTest {

    @Test
    fun washerPlayback_dispatchesLightTapChunksAndUpdatesOnSpeedChange() {
        val fakeOutput = FakeVibrationOutput()
        var nowMs = 1000L
        val scope = TestScope(UnconfinedTestDispatcher())
        val controller = HapticPlaybackController(
            traceRepository = FakeTraceRepository(),
            vibrationOutput = fakeOutput,
            clockMs = { nowMs },
            scope = scope,
        )

        controller.startCyclePlayback(MachineType.WASHER)
        assertTrue(controller.uiState.value.washer.isPlaying)
        assertEquals(1, fakeOutput.washerTapChunks.size)
        assertEquals(0, fakeOutput.dryerSteadyBuzzStarts)

        // Switching speed re-dispatches washer tap chunk from current position
        nowMs += 400L
        controller.setSpeed(MachineType.WASHER, SpeedOption.X5)
        assertEquals(SpeedOption.X5, controller.uiState.value.washer.speed)
        assertEquals(2, fakeOutput.washerTapChunks.size)

        controller.stopAll()
        assertFalse(controller.uiState.value.washer.isPlaying)
        assertTrue(fakeOutput.cancelCount >= 1)
    }

    @Test
    fun dryerPlayback_startsSteadyBuzzOnceAndDoesNotInterruptOnSpeedChange() {
        val fakeOutput = FakeVibrationOutput()
        var nowMs = 1000L
        val scope = TestScope(UnconfinedTestDispatcher())
        val controller = HapticPlaybackController(
            traceRepository = FakeTraceRepository(),
            vibrationOutput = fakeOutput,
            clockMs = { nowMs },
            scope = scope,
        )

        controller.startCyclePlayback(MachineType.DRYER)
        assertTrue(controller.uiState.value.dryer.isPlaying)
        assertEquals(1, fakeOutput.dryerSteadyBuzzStarts)
        assertEquals(0, fakeOutput.washerTapChunks.size)

        // Speed changes update the graph/readouts without interrupting the steady dryer motor
        nowMs += 500L
        controller.setSpeed(MachineType.DRYER, SpeedOption.X10)
        assertEquals(SpeedOption.X10, controller.uiState.value.dryer.speed)
        assertEquals(1, fakeOutput.dryerSteadyBuzzStarts)

        controller.stopAll()
        assertFalse(controller.uiState.value.dryer.isPlaying)
        assertTrue(fakeOutput.cancelCount >= 1)
    }

    @Test
    fun manualHoldPadAndPulse_alwaysUseAmplitudeControlAndCancelCleanly() {
        val fakeOutput = FakeVibrationOutput()
        val scope = TestScope(UnconfinedTestDispatcher())
        val controller = HapticPlaybackController(
            traceRepository = FakeTraceRepository(),
            vibrationOutput = fakeOutput,
            scope = scope,
        )

        controller.setManualIntensity(0.8f)
        controller.setHoldPadPressed(true)
        assertTrue(controller.uiState.value.manual.isHoldingPad)
        assertEquals(0.8f, fakeOutput.holdCalls.last(), 1e-5f)

        controller.setHoldPadPressed(false)
        assertFalse(controller.uiState.value.manual.isHoldingPad)
        assertTrue(fakeOutput.cancelCount >= 1)

        controller.togglePulsePattern()
        assertTrue(controller.uiState.value.manual.isPulseRunning)
        assertEquals(Triple(250L, 400L, 0.8f), fakeOutput.pulseCalls.last())

        controller.stopAll()
        assertFalse(controller.uiState.value.manual.isPulseRunning)
    }
}
