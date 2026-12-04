package com.washerbug.haptics.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.washerbug.haptics.haptics.HapticMapper
import com.washerbug.haptics.haptics.ManualUiState
import com.washerbug.haptics.haptics.OutputMode
import com.washerbug.haptics.ui.components.BackNavButton
import com.washerbug.haptics.ui.components.CardRadius
import com.washerbug.haptics.ui.components.ControlRadius
import com.washerbug.haptics.ui.components.OutputModeSegment
import com.washerbug.haptics.ui.components.PlayGlyph
import com.washerbug.haptics.ui.components.SectionCard
import com.washerbug.haptics.ui.components.StopGlyph
import com.washerbug.haptics.ui.components.WasherBugActionButton
import com.washerbug.haptics.ui.components.pressScale
import com.washerbug.haptics.ui.theme.GeistMonoFontFamily
import com.washerbug.haptics.ui.theme.LocalReducedMotion
import com.washerbug.haptics.ui.theme.WasherBugColors
import kotlin.math.roundToInt

private val PadEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

@Composable
fun ManualScreen(
    manual: ManualUiState,
    outputMode: OutputMode,
    onOutputModeSelected: (OutputMode) -> Unit,
    onIntensityChanged: (Float) -> Unit,
    onHoldPadChanged: (Boolean) -> Unit,
    onPulseOnTextChanged: (String) -> Unit,
    onPulseOffTextChanged: (String) -> Unit,
    onAdjustPulseOn: (Long) -> Unit,
    onAdjustPulseOff: (Long) -> Unit,
    onPulseRepeatChanged: (Boolean) -> Unit,
    onTogglePulse: () -> Unit,
    onBack: () -> Unit,
) {
    val percent = (manual.intensity * 100f).roundToInt()
    val amp = HapticMapper.toHapticAmplitude(manual.intensity)
    val buzzerPair = HapticMapper.buildHoldBuzzerTimings(manual.intensity)
    val modeReadout = when (outputMode) {
        OutputMode.HAPTIC -> "Amplitude $amp / 255"
        OutputMode.BUZZER -> "Duty cycle ${buzzerPair[1]} ms on / ${buzzerPair[0]} ms off"
    }

    Scaffold(
        containerColor = WasherBugColors.OffWhite,
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isWide = maxWidth >= 680.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 900.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = innerPadding.calculateTopPadding() + 14.dp,
                        bottom = innerPadding.calculateBottomPadding() + 24.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Top bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BackNavButton(onClick = onBack)
                    OutputModeSegment(
                        mode = outputMode,
                        onModeSelected = onOutputModeSelected,
                        compact = true,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Manual",
                        style = MaterialTheme.typography.headlineMedium,
                        color = WasherBugColors.DeepTeal,
                    )
                    Text(
                        text = "Direct vibration control in ${outputMode.label} mode",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WasherBugColors.InkMuted,
                    )
                }

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        HoldPadCard(
                            intensity = manual.intensity,
                            percent = percent,
                            modeReadout = modeReadout,
                            isHoldingPad = manual.isHoldingPad,
                            onIntensityChanged = onIntensityChanged,
                            onHoldPadChanged = onHoldPadChanged,
                            modifier = Modifier.weight(1f),
                        )
                        PulsePatternCard(
                            manual = manual,
                            onPulseOnTextChanged = onPulseOnTextChanged,
                            onPulseOffTextChanged = onPulseOffTextChanged,
                            onAdjustPulseOn = onAdjustPulseOn,
                            onAdjustPulseOff = onAdjustPulseOff,
                            onPulseRepeatChanged = onPulseRepeatChanged,
                            onTogglePulse = onTogglePulse,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    HoldPadCard(
                        intensity = manual.intensity,
                        percent = percent,
                        modeReadout = modeReadout,
                        isHoldingPad = manual.isHoldingPad,
                        onIntensityChanged = onIntensityChanged,
                        onHoldPadChanged = onHoldPadChanged,
                    )
                    PulsePatternCard(
                        manual = manual,
                        onPulseOnTextChanged = onPulseOnTextChanged,
                        onPulseOffTextChanged = onPulseOffTextChanged,
                        onAdjustPulseOn = onAdjustPulseOn,
                        onAdjustPulseOff = onAdjustPulseOff,
                        onPulseRepeatChanged = onPulseRepeatChanged,
                        onTogglePulse = onTogglePulse,
                    )
                }
            }
        }
    }
}

@Composable
private fun HoldPadCard(
    intensity: Float,
    percent: Int,
    modeReadout: String,
    isHoldingPad: Boolean,
    onIntensityChanged: (Float) -> Unit,
    onHoldPadChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = LocalReducedMotion.current
    val padBg by animateColorAsState(
        targetValue = if (isHoldingPad) WasherBugColors.DeepTeal else WasherBugColors.PaleTeal,
        animationSpec = if (reducedMotion) snap() else tween(90, easing = PadEase),
        label = "padBg",
    )
    val padBorder by animateColorAsState(
        targetValue = if (isHoldingPad) WasherBugColors.DeepTealPressed else WasherBugColors.DeepTeal,
        animationSpec = if (reducedMotion) snap() else tween(90, easing = PadEase),
        label = "padBorder",
    )
    val padFg = if (isHoldingPad) WasherBugColors.OnTeal else WasherBugColors.DeepTeal

    SectionCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = "Intensity",
                    style = MaterialTheme.typography.titleMedium,
                    color = WasherBugColors.Ink,
                )
                Text(
                    text = "$percent%",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = GeistMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = WasherBugColors.DeepTeal,
                )
            }

            Slider(
                value = intensity,
                onValueChange = onIntensityChanged,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = WasherBugColors.DeepTeal,
                    activeTrackColor = WasherBugColors.DeepTeal,
                    inactiveTrackColor = WasherBugColors.PaleTeal,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .semantics { contentDescription = "Vibration intensity slider" },
            )

            Text(
                text = modeReadout,
                style = MaterialTheme.typography.labelMedium,
                color = WasherBugColors.InkMuted,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .pressScale(isHoldingPad)
                    .clip(RoundedCornerShape(CardRadius))
                    .background(padBg)
                    .border(2.dp, padBorder, RoundedCornerShape(CardRadius))
                    .semantics {
                        contentDescription = "Hold pad to vibrate at $percent percent intensity"
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            onHoldPadChanged(true)
                            try {
                                waitForUpOrCancellation()
                            } finally {
                                onHoldPadChanged(false)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (isHoldingPad) "Vibrating" else "Hold to vibrate",
                        style = MaterialTheme.typography.headlineMedium,
                        color = padFg,
                    )
                    Text(
                        text = if (isHoldingPad) {
                            "Release to stop motor"
                        } else {
                            "Press and hold anywhere on this pad"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isHoldingPad) WasherBugColors.OnTealMuted else WasherBugColors.InkMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun PulsePatternCard(
    manual: ManualUiState,
    onPulseOnTextChanged: (String) -> Unit,
    onPulseOffTextChanged: (String) -> Unit,
    onAdjustPulseOn: (Long) -> Unit,
    onAdjustPulseOff: (Long) -> Unit,
    onPulseRepeatChanged: (Boolean) -> Unit,
    onTogglePulse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Pulse pattern",
                style = MaterialTheme.typography.titleMedium,
                color = WasherBugColors.Ink,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DurationInputColumn(
                    label = "On time (ms)",
                    value = manual.pulseOnMsText,
                    onValueChange = onPulseOnTextChanged,
                    onStep = onAdjustPulseOn,
                    modifier = Modifier.weight(1f),
                )
                DurationInputColumn(
                    label = "Off time (ms)",
                    value = manual.pulseOffMsText,
                    onValueChange = onPulseOffTextChanged,
                    onStep = onAdjustPulseOff,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(RoundedCornerShape(ControlRadius))
                    .background(WasherBugColors.OffWhite)
                    .border(1.dp, WasherBugColors.Rule, RoundedCornerShape(ControlRadius))
                    .clickable(
                        role = Role.Switch,
                        onClick = { onPulseRepeatChanged(!manual.pulseRepeat) },
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Repeat pulse",
                        style = MaterialTheme.typography.bodyLarge,
                        color = WasherBugColors.Ink,
                    )
                    Text(
                        text = if (manual.pulseRepeat) "Loops until stopped" else "Plays one pulse",
                        style = MaterialTheme.typography.labelSmall,
                        color = WasherBugColors.InkMuted,
                    )
                }
                Switch(
                    checked = manual.pulseRepeat,
                    onCheckedChange = onPulseRepeatChanged,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = WasherBugColors.OnTeal,
                        checkedTrackColor = WasherBugColors.DeepTeal,
                        uncheckedThumbColor = WasherBugColors.DeepTeal,
                        uncheckedTrackColor = WasherBugColors.PaleTeal,
                        uncheckedBorderColor = WasherBugColors.Rule,
                    ),
                )
            }

            WasherBugActionButton(
                text = if (manual.isPulseRunning) "Stop pulse pattern" else "Start pulse pattern",
                onClick = onTogglePulse,
                isDestructive = manual.isPulseRunning,
                leadingGlyph = { tint ->
                    if (manual.isPulseRunning) StopGlyph(tint) else PlayGlyph(tint)
                },
            )
        }
    }
}

@Composable
private fun DurationInputColumn(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onStep: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                )
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(
                fontFamily = GeistMonoFontFamily,
                color = WasherBugColors.Ink,
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = WasherBugColors.DeepTeal,
                unfocusedBorderColor = WasherBugColors.Rule,
                focusedLabelColor = WasherBugColors.DeepTeal,
                unfocusedLabelColor = WasherBugColors.InkMuted,
                cursorColor = WasherBugColors.DeepTeal,
                focusedContainerColor = WasherBugColors.OffWhite,
                unfocusedContainerColor = WasherBugColors.OffWhite,
            ),
            shape = RoundedCornerShape(ControlRadius),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StepPill(text = "-50", onClick = { onStep(-50L) }, modifier = Modifier.weight(1f))
            StepPill(text = "+50", onClick = { onStep(50L) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun StepPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = if (pressed) WasherBugColors.PaleTealPressed else WasherBugColors.PaleTeal,
        animationSpec = if (reducedMotion) snap() else tween(90, easing = PadEase),
        label = "stepPillBg",
    )
    Box(
        modifier = modifier
            .pressScale(pressed)
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, WasherBugColors.Rule, RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = WasherBugColors.DeepTeal,
        )
    }
}
