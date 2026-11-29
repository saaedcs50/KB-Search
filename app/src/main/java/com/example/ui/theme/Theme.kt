package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

enum class AppThemeMode(val code: String) {
    OLED_DARK("oled_dark"),
    LIGHT("light"),
    SYSTEM("system");

    companion object {
        fun fromCode(code: String): AppThemeMode =
            entries.firstOrNull { it.code == code } ?: OLED_DARK
    }
}

data class TranscriptTextMetrics(
    val bodyFontSize: TextUnit = 19.sp,
    val bodyLineHeight: TextUnit = 33.sp,
    val isDark: Boolean = true
)

val LocalTranscriptMetrics = staticCompositionLocalOf { TranscriptTextMetrics() }

private val OledDarkColorScheme = darkColorScheme(
    primary = IndigoLuminous,
    onPrimary = IndigoOnPrimary,
    primaryContainer = IndigoDeepContainer,
    onPrimaryContainer = IndigoBright,
    secondary = CyanAccent,
    onSecondary = IndigoOnPrimary,
    secondaryContainer = CyanDeepContainer,
    onSecondaryContainer = CyanAccent,
    tertiary = StatusApprove,
    onTertiary = IndigoOnPrimary,
    background = OledBlack,
    onBackground = OledOnBackground,
    surface = OledSurface,
    onSurface = OledOnBackground,
    surfaceVariant = OledSurfaceVariant,
    onSurfaceVariant = OledOnSurfaceVariant,
    surfaceContainerLowest = OledBlack,
    surfaceContainerLow = OledSurface,
    surfaceContainer = OledSurfaceElevated,
    surfaceContainerHigh = OledSurfaceVariant,
    outline = OledOutline,
    outlineVariant = OledOutlineVariant,
    error = StatusReject,
    onError = OledOnBackground,
    errorContainer = StatusRejectContainerDark,
    onErrorContainer = StatusReject
)

private val HighContrastLightColorScheme = lightColorScheme(
    primary = LightIndigoPrimary,
    onPrimary = LightSurface,
    primaryContainer = LightIndigoContainer,
    onPrimaryContainer = LightOnIndigoContainer,
    secondary = LightCyanSecondary,
    onSecondary = LightSurface,
    secondaryContainer = LightCyanContainer,
    onSecondaryContainer = LightOnBackground,
    tertiary = StatusApprove,
    onTertiary = LightSurface,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightBackground,
    surfaceContainer = LightSurface,
    surfaceContainerHigh = LightSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = StatusReject,
    onError = LightSurface,
    errorContainer = StatusRejectContainerLight,
    onErrorContainer = StatusReject
)

@Composable
fun KbSearchTheme(
    themeMode: AppThemeMode = AppThemeMode.OLED_DARK,
    fontSizeLevel: Int = 1,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.OLED_DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (isDark) OledDarkColorScheme else HighContrastLightColorScheme

    val metrics = when (fontSizeLevel.coerceIn(0, 3)) {
        0 -> TranscriptTextMetrics(bodyFontSize = 16.sp, bodyLineHeight = 28.sp, isDark = isDark)
        1 -> TranscriptTextMetrics(bodyFontSize = 19.sp, bodyLineHeight = 33.sp, isDark = isDark)
        2 -> TranscriptTextMetrics(bodyFontSize = 22.sp, bodyLineHeight = 38.sp, isDark = isDark)
        else -> TranscriptTextMetrics(bodyFontSize = 26.sp, bodyLineHeight = 44.sp, isDark = isDark)
    }

    CompositionLocalProvider(LocalTranscriptMetrics provides metrics) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = KbTypography,
            content = content
        )
    }
}
