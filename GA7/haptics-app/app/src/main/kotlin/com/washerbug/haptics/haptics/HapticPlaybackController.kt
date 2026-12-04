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
    val recentWindow: List<ChartPoint>,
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
    private var tickerJob: Job? = null
    private var washerMotorJob: Job? = null
    private var oneShotPulseJob: Job? = null

    private val _uiState = MutableStateFlow(
        AppUiState(
            hardwareInfo = vibrationOutput.hardwareInfo,
            washer = initialCycleState(MachineType.WASHER, washerTrace),
            dryer = initialCycleState(MachineType.DRYER, dryerTrace),
        ),
    )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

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
        anchorTraceSeconds = state.currentReading.traceSeconds
        anchorWallMs = clockMs()
        activeMachine = type

        updateCycleState(type) { it.copy(isPlaying = true) }

        when (type) {
            MachineType.WASHER -> startWasherTapLoop()
            MachineType.DRYER -> {
                washerMotorJob?.cancel()
                washerMotorJob = null
                vibrationOutput.startDryerSteadyBuzz()
            }
        }
        startTicker(type)
    }

    fun stopCyclePlayback() {
        tickerJob?.cancel()
        tickerJob = null
        washerMotorJob?.cancel()
        washerMotorJob = null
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
                    recentWindow = HapticMapper.buildHistoryWindow(state.trace, currentSec),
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
            if (type == MachineType.WASHER) {
                startWasherTapLoop()
            }
            // Dryer runs a constant steady buzz, so speed changes only update the graph/readouts.
        } else {
            updateCycleState(type) { it.copy(speed = speed) }
        }
    }

    fun setManualIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(0f, 1f)
        _uiState.update { it.copy(manual = it.manual.copy(intensity = clamped)) }
        if (_uiState.value.manual.isHoldingPad) {
            vibrationOutput.playHoldContinuous(clamped)
        } else if (_uiState.value.manual.isPulseRunning) {
            startPulsePattern()
        }
    }

    fun setHoldPadPressed(pressed: Boolean) {
        if (pressed) {
            stopCyclePlayback()
            stopPulsePatternInternal()
            _uiState.update { it.copy(manual = it.manual.copy(isHoldingPad = true)) }
            vibrationOutput.playHoldContinuous(_uiState.value.manual.intensity)
        } else if (_uiState.value.manual.isHoldingPad) {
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
        washerMotorJob?.cancel()
        washerMotorJob = null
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

    private fun startWasherTapLoop() {
        washerMotorJob?.cancel()
        washerMotorJob = scope.launch {
            while (isActive && activeMachine == MachineType.WASHER) {
                val state = cycleStateFor(MachineType.WASHER)
                val traceSec = computeCurrentTraceSeconds(state.trace, state.speed.multiplier)
                val chunk = HapticMapper.buildWasherTapChunk(
                    trace = state.trace,
                    startTraceSeconds = traceSec,
                    speedMultiplier = state.speed.multiplier,
                )
                vibrationOutput.playWasherTapChunk(chunk)
                delay(chunk.nextDispatchDelayMs)
            }
        }
    }

    private fun stopManualOutputs() {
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

    private fun startTicker(type: MachineType) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive && activeMachine == type) {
                delay(UI_TICK_MS)
                if (activeMachine != type) break
                val state = cycleStateFor(type)
                val traceSec = computeCurrentTraceSeconds(state.trace, state.speed.multiplier)
                val reading = HapticMapper.sampleAt(state.trace, traceSec)
                val window = HapticMapper.buildHistoryWindow(state.trace, traceSec)
                updateCycleState(type) {
                    it.copy(
                        currentReading = reading,
                        recentWindow = window,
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
            recentWindow = HapticMapper.buildHistoryWindow(trace, 0.0),
        )
    }

    companion object {
        private const val UI_TICK_MS = 33L
    }
}
