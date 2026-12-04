package com.washerbug.haptics.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.washerbug.haptics.R
import com.washerbug.haptics.haptics.AppUiState
import com.washerbug.haptics.haptics.OutputMode
import com.washerbug.haptics.ui.components.CardRadius
import com.washerbug.haptics.ui.components.ChevronRightGlyph
import com.washerbug.haptics.ui.components.DryerGlyph
import com.washerbug.haptics.ui.components.ManualGlyph
import com.washerbug.haptics.ui.components.OutputModeSegment
import com.washerbug.haptics.ui.components.SectionCard
import com.washerbug.haptics.ui.components.WasherGlyph
import com.washerbug.haptics.ui.components.pressScale
import com.washerbug.haptics.ui.theme.LocalReducedMotion
import com.washerbug.haptics.ui.theme.WasherBugColors
import java.util.Locale

private val CardEase = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1.0f)

@Composable
fun HomeScreen(
    state: AppUiState,
    onOutputModeSelected: (OutputMode) -> Unit,
    onOpenWasher: () -> Unit,
    onOpenDryer: () -> Unit,
    onOpenManual: () -> Unit,
) {
    Scaffold(
        containerColor = WasherBugColors.OffWhite,
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val columns = if (maxWidth >= 600.dp) 2 else 1
            val contentPad = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = innerPadding.calculateTopPadding() + 20.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            )

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp),
                contentPadding = contentPad,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(span = { GridItemSpan(columns) }) {
                    HomeHeader()
                }

                item(span = { GridItemSpan(columns) }) {
                    OutputModeCard(
                        state = state,
                        onOutputModeSelected = onOutputModeSelected,
                    )
                }

                item {
                    val wTrace = state.washer.trace
                    HomeModeCard(
                        title = "Washer",
                        subtitle = "Wash agitation from ${wTrace.sourceLabel}",
                        meta = String.format(
                            Locale.US,
                            "%s · %d s · %.1f–%.1f mg",
                            wTrace.startTimestamp,
                            wTrace.sampleCount,
                            wTrace.minTotalMg,
                            wTrace.maxTotalMg,
                        ),
                        actionLabel = "Open washer",
                        icon = { WasherGlyph(WasherBugColors.DeepTeal, size = 28.dp) },
                        onClick = onOpenWasher,
                    )
                }

                item {
                    val dTrace = state.dryer.trace
                    HomeModeCard(
                        title = "Dryer",
                        subtitle = "Drying tumble from ${dTrace.sourceLabel}",
                        meta = String.format(
                            Locale.US,
                            "%s · %d s · %.1f–%.1f mg",
                            dTrace.startTimestamp,
                            dTrace.sampleCount,
                            dTrace.minTotalMg,
                            dTrace.maxTotalMg,
                        ),
                        actionLabel = "Open dryer",
                        icon = { DryerGlyph(WasherBugColors.DeepTeal, size = 28.dp) },
                        onClick = onOpenDryer,
                    )
                }

                item(span = { GridItemSpan(columns) }) {
                    HomeModeCard(
                        title = "Manual",
                        subtitle = "Hold-to-vibrate pad and pulse pattern generator",
                        meta = "Intensity 0–100% · On/off pulse timing",
                        actionLabel = "Open manual",
                        icon = { ManualGlyph(WasherBugColors.DeepTeal, size = 28.dp) },
                        onClick = onOpenManual,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHeader() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_washerbug_wordmark),
            contentDescription = "WasherBug",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .height(36.dp)
                .widthIn(max = 228.dp),
        )
        Text(
            text = "Vibration replay from logged laundry runs",
            style = MaterialTheme.typography.bodyLarge,
            color = WasherBugColors.InkMuted,
        )
    }
}

@Composable
private fun OutputModeCard(
    state: AppUiState,
    onOutputModeSelected: (OutputMode) -> Unit,
) {
    val hw = state.hardwareInfo
    val capabilityLine = when {
        !hw.hasVibrator -> "${hw.deviceLabel} · No vibration motor reported"
        hw.supportsEnvelopeEffects -> "${hw.deviceLabel} · Amplitude & envelope API"
        hw.hasAmplitudeControl -> "${hw.deviceLabel} · Amplitude control"
        else -> "${hw.deviceLabel} · On/off motor only"
    }

    SectionCard {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Motor output mode",
                    style = MaterialTheme.typography.titleMedium,
                    color = WasherBugColors.Ink,
                )
                Text(
                    text = state.outputMode.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = WasherBugColors.DeepTeal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(WasherBugColors.PaleTeal)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            OutputModeSegment(
                mode = state.outputMode,
                onModeSelected = onOutputModeSelected,
                compact = false,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = state.outputMode.description,
                style = MaterialTheme.typography.bodyMedium,
                color = WasherBugColors.Ink,
            )
            Text(
                text = capabilityLine,
                style = MaterialTheme.typography.labelSmall,
                color = WasherBugColors.InkMuted,
            )
        }
    }
}

@Composable
private fun HomeModeCard(
    title: String,
    subtitle: String,
    meta: String,
    actionLabel: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = if (pressed) WasherBugColors.PaleTeal else WasherBugColors.CardWhite,
        animationSpec = if (reducedMotion) snap() else tween(90, easing = CardEase),
        label = "homeCardBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (pressed) WasherBugColors.DeepTeal else WasherBugColors.Rule,
        animationSpec = if (reducedMotion) snap() else tween(90, easing = CardEase),
        label = "homeCardBorder",
    )
    val shape = RoundedCornerShape(CardRadius)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(pressed)
            .defaultMinSize(minHeight = 112.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(WasherBugColors.PaleTeal),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = WasherBugColors.DeepTeal,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = WasherBugColors.Ink,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = WasherBugColors.InkMuted,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = WasherBugColors.DeepTeal,
                )
                ChevronRightGlyph(color = WasherBugColors.DeepTeal, size = 16.dp)
            }
        }
    }
}
