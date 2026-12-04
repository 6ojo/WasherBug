package com.washerbug.haptics.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.washerbug.haptics.R

object WasherBugColors {
    val DeepTeal = Color(0xFF06525C)
    val DeepTealPressed = Color(0xFF043D45)
    val MidTeal = Color(0xFF1F7A82)
    val SoftTeal = Color(0xFF53918D)
    val MutedTeal = Color(0xFF8BB2AC)
    val PaleTeal = Color(0xFFDCEBE8)
    val PaleTealPressed = Color(0xFFC8DFDA)
    val OffWhite = Color(0xFFF7F9F8)
    val CardWhite = Color(0xFFFFFFFF)
    val Rule = Color(0xFFD3DEDB)
    val Ink = Color(0xFF0E2A2E)
    val InkMuted = Color(0xFF476468)
    val OnTeal = Color(0xFFF7F9F8)
    val OnTealMuted = Color(0xFFC9DFDC)
    val StopRed = Color(0xFFA63232)
    val StopRedPressed = Color(0xFF872626)
    val StopRedSurface = Color(0xFFFBEAE9)
}

val GeistFontFamily = FontFamily(
    Font(R.font.geist_regular, FontWeight.Normal),
    Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
    Font(R.font.geist_bold, FontWeight.Bold),
)

val GeistMonoFontFamily = FontFamily(
    Font(R.font.geist_mono_medium, FontWeight.Medium),
    Font(R.font.geist_mono_semibold, FontWeight.SemiBold),
)

val WasherBugTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = GeistFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = GeistFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = GeistFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = GeistFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = GeistFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = GeistFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = GeistFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = GeistMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = GeistMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)

private val WasherBugLightColorScheme = lightColorScheme(
    primary = WasherBugColors.DeepTeal,
    onPrimary = WasherBugColors.OnTeal,
    primaryContainer = WasherBugColors.PaleTeal,
    onPrimaryContainer = WasherBugColors.DeepTeal,
    secondary = WasherBugColors.MidTeal,
    onSecondary = WasherBugColors.OnTeal,
    secondaryContainer = WasherBugColors.PaleTeal,
    onSecondaryContainer = WasherBugColors.Ink,
    background = WasherBugColors.OffWhite,
    onBackground = WasherBugColors.Ink,
    surface = WasherBugColors.CardWhite,
    onSurface = WasherBugColors.Ink,
    surfaceVariant = WasherBugColors.PaleTeal,
    onSurfaceVariant = WasherBugColors.InkMuted,
    outline = WasherBugColors.Rule,
    outlineVariant = WasherBugColors.Rule,
    error = WasherBugColors.StopRed,
    onError = Color.White,
    errorContainer = WasherBugColors.StopRedSurface,
    onErrorContainer = WasherBugColors.StopRed,
)

val LocalReducedMotion = staticCompositionLocalOf { false }

private fun isReducedMotionEnabled(context: Context): Boolean {
    return try {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        scale == 0f
    } catch (_: Exception) {
        false
    }
}

@Composable
fun WasherBugTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { isReducedMotionEnabled(context) }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(
            colorScheme = WasherBugLightColorScheme,
            typography = WasherBugTypography,
            content = content,
        )
    }
}
