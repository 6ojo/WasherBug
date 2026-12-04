package com.washerbug.haptics.haptics

import com.washerbug.haptics.data.MachineType
import com.washerbug.haptics.data.TraceRepository
import com.washerbug.haptics.data.VibrationTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class CycleUiState(
    val machineType: MachineType,
    val trace: VibrationTrace,
    val isPlaying: Boolean = false,
    val speed: SpeedOption = SpeedOption.X1,
    val currentReading: InterpolatedReading,
    val recentWindow: List<InterpolatedReading>,
)

data class ManualUiState(
    val intensity: Float = 0.65f,
    val isHoldingPad: Boolean = false,
    val pulseOnMsText: String = "250",
    val pulseOffMsText: String = "400",
    val pulseRepeat: Boolean = true,
    val isPulseRunning: Boolean = false,
)

data class AppUiState(
    val outputMode: OutputMode = OutputMode.HAPTIC,
    val hardwareInfo: HardwareHapticsInfo,
    val washer: CycleUiState,
    val dryer: CycleUiState,
    val manual: ManualUiState = ManualUiState(),
)

class HapticPlaybackController(
    traceRepository: TraceRepository,
    private val vibrationOutput: VibrationOutput,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val washerTrace = traceRepository.getTrace(MachineType.WASHER)
    private val dryerTrace = traceRepository.getTrace(MachineType.DRYER)

    private var activeMachine: MachineType? = null
    private var anchorTraceSeconds: Double = 0.0
    private var anchorWallMs: Long = 0L
    private var lastMotorDispatchWallMs: Long = 0L
    private var tickerJob: Job? = null
    private var holdJob: Job? = null
    private var oneShotPulseJob: Job? = null

    private val _uiState = MutableStateFlow(
        AppUiState(
            outputMode = OutputMode.HAPTIC,
            hardwareInfo = vibrationOutput.hardwareInfo,
            washer = initialCycleState(MachineType.WASHER, washerTrace),
            dryer = initialCycleState(MachineType.DRYER, dryerTrace),
        ),
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    fun setOutputMode(mode: OutputMode) {
        if (_uiState.value.outputMode == mode) return
        _uiState.update { it.copy(outputMode = mode) }

        val runningMachine = activeMachine
        if (runningMachine != null) {
            restartMotorFromCurrentPosition(runningMachine)
        } else if (_uiState.value.manual.isHoldingPad) {
            restartHoldLoop()
        } else if (_uiState.value.manual.isPulseRunning) {
            startPulsePattern()
        }
    }

    fun toggleCyclePlayback(type: MachineType) {
        val current = cycleStateFor(type)
        if (current.isPlaying) {
            stopCyclePlayback()
        } else {
            startCyclePlayback(type)
        }
    }

    fun startCyclePlayback(type: MachineType) {
        stopManualOutputs()
        if (activeMachine != null && activeMachine != type) {
            stopCyclePlayback()
        }
        val state = cycleStateFor(type)
        val trace = state.trace
        anchorTraceSeconds = state.currentReading.traceSeconds
        anchorWallMs = clockMs()
        activeMachine = type

        updateCycleState(type) { it.copy(isPlaying = true) }
        dispatchCycleChunk(trace, anchorTraceSeconds, state.speed.multiplier, _uiState.value.outputMode)
        startTicker(type)
    }

    fun stopCyclePlayback() {
        tickerJob?.cancel()
        tickerJob = null
        val prev = activeMachine
        if (prev != null) {
            val state = cycleStateFor(prev)
            val currentSec = computeCurrentTraceSeconds(state.trace, state.speed.multiplier)
            anchorTraceSeconds = currentSec
            val reading = HapticMapper.sampleAt(state.trace, currentSec)
            updateCycleState(prev) {
                it.copy(
                    isPlaying = false,
                    currentReading = reading,
                    recentWindow = buildHistoryWindow(state.trace, currentSec),
                )
            }
        }
        activeMachine = null
        vibrationOutput.cancel()
    }

    fun setSpeed(type: MachineType, speed: SpeedOption) {
        val prev = cycleStateFor(type)
        if (prev.speed == speed) return
        if (activeMachine == type && prev.isPlaying) {
            anchorTraceSeconds = computeCurrentTraceSeconds(prev.trace, prev.speed.multiplier)
            anchorWallMs = clockMs()
            updateCycleState(type) { it.copy(speed = speed) }
            dispatchCycleChunk(prev.trace, anchorTraceSeconds, speed.multiplier, _uiState.value.outputMode)
        } else {
            updateCycleState(type) { it.copy(speed = speed) }
        }
    }

    fun setManualIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0f, 1f)
        _uiState.update { it.copy(manual = it.manual.copy(intensity = clamped)) }
        if (_uiState.value.manual.isHoldingPad) {
            restartHoldLoop()
        } else if (_uiState.value.manual.isPulseRunning) {
            startPulsePattern()
        }
    }

    fun setHoldPadPressed(pressed: Boolean) {
        if (pressed) {
            stopCyclePlayback()
            stopPulsePatternInternal()
            _uiState.update { it.copy(manual = it.manual.copy(isHoldingPad = true)) }
            restartHoldLoop()
        } else if (_uiState.value.manual.isHoldingPad) {
            holdJob?.cancel()
            holdJob = null
            _uiState.update { it.copy(manual = it.manual.copy(isHoldingPad = false)) }
            vibrationOutput.cancel()
        }
    }

    fun setPulseOnMsText(text: String) {
        val digitsOnly = text.filter { it.isDigit() }.take(4)
        _uiState.update { it.copy(manual = it.manual.copy(pulseOnMsText = digitsOnly)) }
    }

    fun setPulseOffMsText(text: String) {
        val digitsOnly = text.filter { it.isDigit() }.take(4)
        _uiState.update { it.copy(manual = it.manual.copy(pulseOffMsText = digitsOnly)) }
    }

    fun adjustPulseOnMs(deltaMs: Long) {
        val current = _uiState.value.manual.pulseOnMsText.toLongOrNull() ?: 250L
        val next = (current + deltaMs).coerceIn(50L, 3000L)
        _uiState.update { it.copy(manual = it.manual.copy(pulseOnMsText = next.toString())) }
        if (_uiState.value.manual.isPulseRunning) startPulsePattern()
    }

    fun adjustPulseOffMs(deltaMs: Long) {
        val current = _uiState.value.manual.pulseOffMsText.toLongOrNull() ?: 400L
        val next = (current + deltaMs).coerceIn(50L, 3000L)
        _uiState.update { it.copy(manual = it.manual.copy(pulseOffMsText = next.toString())) }
        if (_uiState.value.manual.isPulseRunning) startPulsePattern()
    }

    fun setPulseRepeat(repeat: Boolean) {
        _uiState.update { it.copy(manual = it.manual.copy(pulseRepeat = repeat)) }
        if (_uiState.value.manual.isPulseRunning) {
            startPulsePattern()
        }
    }

    fun togglePulsePattern() {
        if (_uiState.value.manual.isPulseRunning) {
            stopPulsePattern()
        } else {
            startPulsePattern()
        }
    }

    fun startPulsePattern() {
        stopCyclePlayback()
        holdJob?.cancel()
        holdJob = null
        oneShotPulseJob?.cancel()
        val manual = _uiState.value.manual
        val onMs = (manual.pulseOnMsText.toLongOrNull() ?: 250L).coerceIn(20L, 5000L)
        val offMs = (manual.pulseOffMsText.toLongOrNull() ?: 400L).coerceIn(0L, 5000L)
        _uiState.update {
            it.copy(
                manual = it.manual.copy(
                    isHoldingPad = false,
                    isPulseRunning = true,
                    pulseOnMsText = onMs.toString(),
                    pulseOffMsText = offMs.toString(),
                ),
            )
        }
        vibrationOutput.playManualPulse(
            onMs = onMs,
            offMs = offMs,
            repeat = manual.pulseRepeat,
            intensity = manual.intensity,
            mode = _uiState.value.outputMode,
        )
        if (!manual.pulseRepeat) {
            oneShotPulseJob = scope.launch {
                delay(onMs + 40L)
                _uiState.update { it.copy(manual = it.manual.copy(isPulseRunning = false)) }
            }
        }
    }

    fun stopPulsePattern() {
        stopPulsePatternInternal()
        vibrationOutput.cancel()
    }

    fun stopAll() {
        tickerJob?.cancel()
        tickerJob = null
        holdJob?.cancel()
        holdJob = null
        oneShotPulseJob?.cancel()
        oneShotPulseJob = null
        activeMachine = null
        _uiState.update { state ->
            state.copy(
                washer = state.washer.copy(isPlaying = false),
                dryer = state.dryer.copy(isPlaying = false),
                manual = state.manual.copy(isHoldingPad = false, isPulseRunning = false),
            )
        }
        vibrationOutput.cancel()
    }

    private fun restartHoldLoop() {
        holdJob?.cancel()
        val intensity = _uiState.value.manual.intensity
        val mode = _uiState.value.outputMode
        vibrationOutput.playHoldChunk(intensity, mode, HOLD_CHUNK_DURATION_MS)
        holdJob = scope.launch {
            while (isActive && _uiState.value.manual.isHoldingPad) {
                delay(HOLD_REFRESH_INTERVAL_MS)
                if (_uiState.value.manual.isHoldingPad) {
                    vibrationOutput.playHoldChunk(
                        _uiState.value.manual.intensity,
                        _uiState.value.outputMode,
                        HOLD_CHUNK_DURATION_MS,
                    )
                }
            }
        }
    }

    private fun stopManualOutputs() {
        holdJob?.cancel()
        holdJob = null
        oneShotPulseJob?.cancel()
        oneShotPulseJob = null
        _uiState.update {
            it.copy(manual = it.manual.copy(isHoldingPad = false, isPulseRunning = false))
        }
    }

    private fun stopPulsePatternInternal() {
        oneShotPulseJob?.cancel()
        oneShotPulseJob = null
        _uiState.update { it.copy(manual = it.manual.copy(isPulseRunning = false)) }
    }

    private fun restartMotorFromCurrentPosition(type: MachineType) {
        val state = cycleStateFor(type)
        anchorTraceSeconds = computeCurrentTraceSeconds(state.trace, state.speed.multiplier)
        anchorWallMs = clockMs()
        dispatchCycleChunk(state.trace, anchorTraceSeconds, state.speed.multiplier, _uiState.value.outputMode)
    }

    private fun dispatchCycleChunk(
        trace: VibrationTrace,
        startTraceSec: Double,
        speedMultiplier: Int,
        mode: OutputMode,
    ) {
        lastMotorDispatchWallMs = clockMs()
        when (mode) {
            OutputMode.HAPTIC -> {
                val chunk = HapticMapper.buildHapticChunk(
                    trace = trace,
                    startTraceSeconds = startTraceSec,
                    speedMultiplier = speedMultiplier,
                    steps = HAPTIC_CHUNK_STEPS,
                )
                vibrationOutput.playHapticChunk(chunk)
            }
            OutputMode.BUZZER -> {
                val chunk = HapticMapper.buildBuzzerChunk(
                    trace = trace,
                    startTraceSeconds = startTraceSec,
                    speedMultiplier = speedMultiplier,
                    steps = BUZZER_CHUNK_STEPS,
                )
                vibrationOutput.playBuzzerChunk(chunk)
            }
        }
    }

    private fun startTicker(type: MachineType) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && activeMachine == type) {
                delay(UI_TICK_MS)
                if (activeMachine != type) break
                val state = cycleStateFor(type)
                val traceSec = computeCurrentTraceSeconds(state.trace, state.speed.multiplier)
                val reading = HapticMapper.sampleAt(state.trace, traceSec)
                val window = buildHistoryWindow(state.trace, traceSec)
                updateCycleState(type) {
                    it.copy(
                        currentReading = reading,
                        recentWindow = window,
                    )
                }
                if (clockMs() - lastMotorDispatchWallMs >= MOTOR_CHUNK_INTERVAL_MS) {
                    dispatchCycleChunk(
                        trace = state.trace,
                        startTraceSec = traceSec,
                        speedMultiplier = state.speed.multiplier,
                        mode = _uiState.value.outputMode,
                    )
                }
            }
        }
    }

    private fun computeCurrentTraceSeconds(trace: VibrationTrace, speedMultiplier: Int): Double {
        val elapsedWallSec = ((clockMs() - anchorWallMs).coerceAtLeast(0L)) / 1000.0
        val duration = trace.durationSeconds.takeIf { it > 0.0 } ?: 1.0
        val raw = anchorTraceSeconds + elapsedWallSec * speedMultiplier.toDouble()
        return ((raw % duration) + duration) % duration
    }

    private fun cycleStateFor(type: MachineType): CycleUiState = when (type) {
        MachineType.WASHER -> _uiState.value.washer
        MachineType.DRYER -> _uiState.value.dryer
    }

    private fun updateCycleState(type: MachineType, transform: (CycleUiState) -> CycleUiState) {
        _uiState.update { state ->
            when (type) {
                MachineType.WASHER -> state.copy(washer = transform(state.washer))
                MachineType.DRYER -> state.copy(dryer = transform(state.dryer))
            }
        }
    }

    private fun initialCycleState(type: MachineType, trace: VibrationTrace): CycleUiState {
        val startReading = HapticMapper.sampleAt(trace, 0.0)
        return CycleUiState(
            machineType = type,
            trace = trace,
            isPlaying = false,
            speed = SpeedOption.X1,
            currentReading = startReading,
            recentWindow = buildHistoryWindow(trace, 0.0),
        )
    }

    private fun buildHistoryWindow(
        trace: VibrationTrace,
        currentTraceSec: Double,
        windowSeconds: Double = 30.0,
        points: Int = 90,
    ): List<InterpolatedReading> {
        val step = windowSeconds / (points - 1).coerceAtLeast(1)
        return List(points) { idx ->
            val offset = -windowSeconds + idx * step
            HapticMapper.sampleAt(trace, currentTraceSec + offset)
        }
    }

    companion object {
        private const val UI_TICK_MS = 50L
        private const val MOTOR_CHUNK_INTERVAL_MS = 950L
        private const val HAPTIC_CHUNK_STEPS = 22 // 1100 ms at 50 ms/step (150 ms overlap)
        private const val BUZZER_CHUNK_STEPS = 20 // 1000 ms at 50 ms/step
        private const val HOLD_CHUNK_DURATION_MS = 1150L
        private const val HOLD_REFRESH_INTERVAL_MS = 950L
    }
}
