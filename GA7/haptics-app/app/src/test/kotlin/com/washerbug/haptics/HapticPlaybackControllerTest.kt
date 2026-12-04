package com.washerbug.haptics

import com.washerbug.haptics.data.MachineType
import com.washerbug.haptics.data.TraceRepository
import com.washerbug.haptics.data.VibrationSample
import com.washerbug.haptics.data.VibrationTrace
import com.washerbug.haptics.haptics.BuzzerWaveform
import com.washerbug.haptics.haptics.HapticPlaybackController
import com.washerbug.haptics.haptics.HapticWaveform
import com.washerbug.haptics.haptics.HardwareHapticsInfo
import com.washerbug.haptics.haptics.OutputMode
import com.washerbug.haptics.haptics.SpeedOption
import com.washerbug.haptics.haptics.VibrationOutput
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
        supportsEnvelopeEffects = true,
        deviceLabel = "Test Device",
    )

    var hapticLoopCount = 0
    var buzzerLoopCount = 0
    var holdCalls = mutableListOf<Pair<Float, OutputMode>>()
    var pulseCalls = mutableListOf<OutputMode>()
    var cancelCount = 0

    override fun playHapticChunk(waveform: HapticWaveform) {
        hapticLoopCount++
    }

    override fun playBuzzerChunk(waveform: BuzzerWaveform) {
        buzzerLoopCount++
    }

    override fun playHoldChunk(intensity: Float, mode: OutputMode, durationMs: Long) {
        holdCalls.add(intensity to mode)
    }

    override fun playManualPulse(
        onMs: Long,
        offMs: Long,
        repeat: Boolean,
        intensity: Float,
        mode: OutputMode,
    ) {
        pulseCalls.add(mode)
    }

    override fun cancel() {
        cancelCount++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HapticPlaybackControllerTest {

    @Test
    fun cyclePlayback_switchesBetweenHapticAndBuzzerLiveAndStopsOnStopAll() {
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
        assertEquals(1, fakeOutput.hapticLoopCount)
        assertEquals(0, fakeOutput.buzzerLoopCount)

        // Switching to Buzzer while playing dispatches a buzzer loop immediately
        controller.setOutputMode(OutputMode.BUZZER)
        assertEquals(OutputMode.BUZZER, controller.uiState.value.outputMode)
        assertEquals(1, fakeOutput.buzzerLoopCount)

        // Switching speed re-dispatches in current mode
        nowMs += 500L
        controller.setSpeed(MachineType.WASHER, SpeedOption.X5)
        assertEquals(SpeedOption.X5, controller.uiState.value.washer.speed)
        assertEquals(2, fakeOutput.buzzerLoopCount)

        // Stopping clears playback and cancels motor
        controller.stopAll()
        assertFalse(controller.uiState.value.washer.isPlaying)
        assertTrue(fakeOutput.cancelCount >= 1)
    }

    @Test
    fun manualHoldPadAndPulse_dispatchAndCancelCleanly() {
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
        assertEquals(0.8f to OutputMode.HAPTIC, fakeOutput.holdCalls.last())

        controller.setHoldPadPressed(false)
        assertFalse(controller.uiState.value.manual.isHoldingPad)
        assertTrue(fakeOutput.cancelCount >= 1)

        controller.setOutputMode(OutputMode.BUZZER)
        controller.togglePulsePattern()
        assertTrue(controller.uiState.value.manual.isPulseRunning)
        assertEquals(OutputMode.BUZZER, fakeOutput.pulseCalls.last())

        controller.stopAll()
        assertFalse(controller.uiState.value.manual.isPulseRunning)
    }
}
