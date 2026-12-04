package com.washerbug.haptics

import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.washerbug.haptics.data.AssetTraceRepository
import com.washerbug.haptics.data.MachineType
import com.washerbug.haptics.data.VibrationSample
import com.washerbug.haptics.data.VibrationTrace
import com.washerbug.haptics.haptics.AppUiState
import com.washerbug.haptics.haptics.CycleUiState
import com.washerbug.haptics.haptics.HapticMapper
import com.washerbug.haptics.haptics.HapticPlaybackController
import com.washerbug.haptics.haptics.HardwareHapticsInfo
import com.washerbug.haptics.haptics.OutputMode
import com.washerbug.haptics.haptics.SystemVibratorOutput
import com.washerbug.haptics.navigation.AppRoute
import com.washerbug.haptics.ui.screens.CycleSimScreen
import com.washerbug.haptics.ui.screens.HomeScreen
import com.washerbug.haptics.ui.screens.ManualScreen
import com.washerbug.haptics.ui.theme.WasherBugTheme

class MainActivity : ComponentActivity() {
    private lateinit var playbackController: HapticPlaybackController

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        // Keep screen awake while the demo app is in the foreground.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        playbackController = HapticPlaybackController(
            traceRepository = AssetTraceRepository(applicationContext),
            vibrationOutput = SystemVibratorOutput(applicationContext),
        )

        setContent {
            WasherBugTheme {
                WasherBugHapticsApp(controller = playbackController)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Stop all vibration immediately when backgrounded or when the screen locks.
        playbackController.stopAll()
    }

    override fun onDestroy() {
        super.onDestroy()
        playbackController.stopAll()
    }
}

@Composable
fun WasherBugHapticsApp(controller: HapticPlaybackController) {
    val state by controller.uiState.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(AppRoute.Home)

    fun navigateBack() {
        controller.stopAll()
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        }
    }

    NavDisplay(
        backStack = backStack,
        onBack = { navigateBack() },
        entryProvider = { route ->
            when (route) {
                is AppRoute.Home -> NavEntry(route) {
                    HomeScreen(
                        state = state,
                        onOutputModeSelected = controller::setOutputMode,
                        onOpenWasher = {
                            controller.stopAll()
                            backStack.add(AppRoute.Washer)
                        },
                        onOpenDryer = {
                            controller.stopAll()
                            backStack.add(AppRoute.Dryer)
                        },
                        onOpenManual = {
                            controller.stopAll()
                            backStack.add(AppRoute.Manual)
                        },
                    )
                }

                is AppRoute.Washer -> NavEntry(route) {
                    CycleSimScreen(
                        cycleState = state.washer,
                        outputMode = state.outputMode,
                        onOutputModeSelected = controller::setOutputMode,
                        onTogglePlay = { controller.toggleCyclePlayback(MachineType.WASHER) },
                        onSpeedSelected = { speed -> controller.setSpeed(MachineType.WASHER, speed) },
                        onBack = { navigateBack() },
                    )
                }

                is AppRoute.Dryer -> NavEntry(route) {
                    CycleSimScreen(
                        cycleState = state.dryer,
                        outputMode = state.outputMode,
                        onOutputModeSelected = controller::setOutputMode,
                        onTogglePlay = { controller.toggleCyclePlayback(MachineType.DRYER) },
                        onSpeedSelected = { speed -> controller.setSpeed(MachineType.DRYER, speed) },
                        onBack = { navigateBack() },
                    )
                }

                is AppRoute.Manual -> NavEntry(route) {
                    ManualScreen(
                        manual = state.manual,
                        outputMode = state.outputMode,
                        onOutputModeSelected = controller::setOutputMode,
                        onIntensityChanged = controller::setManualIntensity,
                        onHoldPadChanged = controller::setHoldPadPressed,
                        onPulseOnTextChanged = controller::setPulseOnMsText,
                        onPulseOffTextChanged = controller::setPulseOffMsText,
                        onAdjustPulseOn = controller::adjustPulseOnMs,
                        onAdjustPulseOff = controller::adjustPulseOffMs,
                        onPulseRepeatChanged = controller::setPulseRepeat,
                        onTogglePulse = controller::togglePulsePattern,
                        onBack = { navigateBack() },
                    )
                }

                else -> error("Unknown route: $route")
            }
        },
    )
}

@Preview(name = "Phone", device = Devices.PHONE, showBackground = true)
@Preview(name = "Foldable", device = Devices.FOLDABLE, showBackground = true)
@Preview(name = "Tablet", device = Devices.TABLET, showBackground = true)
annotation class FormFactorPreviews

@FormFactorPreviews
@Composable
private fun HomeScreenPreview() {
    val sample = VibrationSample(0.0, "11:27:43", 5.2, 11.8, 9.9, 16.3, "washing")
    val trace = VibrationTrace(
        id = "washer",
        title = "Washer",
        phase = "Wash agitation",
        sourceFile = "GA5/data/raw/testing_1.txt",
        sourceLabel = "GA5 test 1",
        startTimestamp = "11:27:43",
        endTimestamp = "11:29:24",
        durationSeconds = 100.97,
        sampleCount = 102,
        sampleRateHz = 1.0,
        minTotalMg = 4.78,
        maxTotalMg = 21.54,
        samples = listOf(sample),
    )
    val reading = HapticMapper.sampleAt(trace, 0.0)
    val cycle = CycleUiState(MachineType.WASHER, trace, false, currentReading = reading, recentWindow = listOf(reading))
    val previewState = AppUiState(
        outputMode = OutputMode.HAPTIC,
        hardwareInfo = HardwareHapticsInfo(true, true, true, "Pixel 10 Pro"),
        washer = cycle,
        dryer = cycle.copy(machineType = MachineType.DRYER),
    )
    WasherBugTheme {
        HomeScreen(
            state = previewState,
            onOutputModeSelected = {},
            onOpenWasher = {},
            onOpenDryer = {},
            onOpenManual = {},
        )
    }
}
