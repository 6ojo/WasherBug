package com.washerbug.haptics.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.washerbug.haptics.data.MachineType
import com.washerbug.haptics.haptics.CycleUiState
import com.washerbug.haptics.haptics.OutputMode
import com.washerbug.haptics.haptics.SpeedOption
import com.washerbug.haptics.ui.components.BackNavButton
import com.washerbug.haptics.ui.components.CardRadius
import com.washerbug.haptics.ui.components.ControlRadius
import com.washerbug.haptics.ui.components.OutputModeSegment
import com.washerbug.haptics.ui.components.PlayGlyph
import com.washerbug.haptics.ui.components.SectionCard
import com.washerbug.haptics.ui.components.StopGlyph
import com.washerbug.haptics.ui.components.VibrationTraceChart
import com.washerbug.haptics.ui.components.WasherBugActionButton
import com.washerbug.haptics.ui.components.pressScale
import com.washerbug.haptics.ui.theme.GeistMonoFontFamily
import com.washerbug.haptics.ui.theme.LocalReducedMotion
import com.washerbug.haptics.ui.theme.WasherBugColors
import java.util.Locale
import kotlin.math.roundToInt

private val ChipEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

@Composable
fun CycleSimScreen(
    cycleState: CycleUiState,
    outputMode: OutputMode,
    onOutputModeSelected: (OutputMode) -> Unit,
    onTogglePlay: () -> Unit,
    onSpeedSelected: (SpeedOption) -> Unit,
    onBack: () -> Unit,
) {
    val trace = cycleState.trace
    val reading = cycleState.currentReading
    val drivePercent = (reading.normalized * 100f).roundToInt()
    val playVerbLabel = when (cycleState.machineType) {
        MachineType.WASHER -> "Play washer cycle"
        MachineType.DRYER -> "Play dryer cycle"
    }
    val displayClassifierLabel = reading.label.replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString()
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = innerPadding.calculateTopPadding() + 14.dp,
                        bottom = innerPadding.calculateBottomPadding() + 24.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Top bar: Back + compact global Haptic/Buzzer toggle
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

                // Title
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = trace.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = WasherBugColors.DeepTeal,
                    )
                    Text(
                        text = "${trace.phase} · Loops automatically",
                        style = MaterialTheme.typography.bodyMedium,
                        color = WasherBugColors.InkMuted,
                    )
                }

                // Deep teal result band matching WasherBug presentation cards
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CardRadius))
                        .background(WasherBugColors.DeepTeal)
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Logged classifier label",
                                style = MaterialTheme.typography.labelSmall,
                                color = WasherBugColors.OnTealMuted,
                            )
                            Text(
                                text = displayClassifierLabel,
                                style = MaterialTheme.typography.displaySmall,
                                color = WasherBugColors.OnTeal,
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = String.format(Locale.US, "%.1f mg", reading.totalMg),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontFamily = GeistMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = WasherBugColors.OnTeal,
                            )
                            Text(
                                text = "Motor drive $drivePercent% · ${outputMode.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = WasherBugColors.OnTealMuted,
                            )
                        }
                    }

                    // Source disclosure line inside band
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(WasherBugColors.DeepTealPressed)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Replaying logged data · ${trace.sourceLabel}, ${reading.timestamp}",
                            style = MaterialTheme.typography.labelMedium,
                            color = WasherBugColors.OnTeal,
                        )
                    }
                }

                // Live scrolling trace card
                SectionCard {
                    VibrationTraceChart(
                        window = cycleState.recentWindow,
                        maxScaleMg = trace.maxTotalMg,
                        isPlaying = cycleState.isPlaying,
                        modifier = Modifier.padding(16.dp),
                    )
                }

                // Playback controls card
                SectionCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        WasherBugActionButton(
                            text = if (cycleState.isPlaying) "Stop" else playVerbLabel,
                            onClick = onTogglePlay,
                            isDestructive = cycleState.isPlaying,
                            leadingGlyph = { tint ->
                                if (cycleState.isPlaying) StopGlyph(tint) else PlayGlyph(tint)
                            },
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Replay speed",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = WasherBugColors.Ink,
                                )
                                Text(
                                    text = if (cycleState.speed == SpeedOption.X1) {
                                        "1x (real log rate)"
                                    } else {
                                        "${cycleState.speed.label} time-lapse"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WasherBugColors.InkMuted,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SpeedOption.entries.forEach { option ->
                                    SpeedChip(
                                        option = option,
                                        selected = option == cycleState.speed,
                                        onClick = { onSpeedSelected(option) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedChip(
    option: SpeedOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = when {
            selected && pressed -> WasherBugColors.DeepTealPressed
            selected -> WasherBugColors.DeepTeal
            pressed -> WasherBugColors.PaleTealPressed
            else -> WasherBugColors.PaleTeal
        },
        animationSpec = if (reducedMotion) snap() else tween(90, easing = ChipEase),
        label = "speedChipBg",
    )
    val fg = if (selected) WasherBugColors.OnTeal else WasherBugColors.DeepTeal
    val shape = RoundedCornerShape(ControlRadius)

    Box(
        modifier = modifier
            .pressScale(pressed)
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bg)
            .border(
                width = 1.dp,
                color = if (selected) WasherBugColors.DeepTeal else WasherBugColors.Rule,
                shape = shape,
            )
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = option.label,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = GeistMonoFontFamily),
            color = fg,
        )
    }
}
