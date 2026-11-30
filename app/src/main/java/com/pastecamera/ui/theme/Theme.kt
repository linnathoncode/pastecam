package com.pastecamera.ui.theme

// Porcelain Light/Dark theme wrapper bridging DesignTokens with Material 3 defaults.

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

private val PasteCameraLightScheme = lightColorScheme(
    primary = PorcelainLightColors.cta,
    onPrimary = PorcelainLightColors.onCta,
    secondary = PorcelainLightColors.accent,
    background = PorcelainLightColors.bg,
    onBackground = PorcelainLightColors.ink,
    surface = PorcelainLightColors.sub,
    onSurface = PorcelainLightColors.ink,
    surfaceVariant = PorcelainLightColors.hover,
    onSurfaceVariant = PorcelainLightColors.ink2,
    outline = PorcelainLightColors.lineStrong,
    outlineVariant = PorcelainLightColors.line,
    error = PorcelainLightColors.neg,
)

private val PasteCameraDarkScheme = darkColorScheme(
    primary = PorcelainDarkColors.cta,
    onPrimary = PorcelainDarkColors.onCta,
    secondary = PorcelainDarkColors.accent,
    background = PorcelainDarkColors.bg,
    onBackground = PorcelainDarkColors.ink,
    surface = PorcelainDarkColors.sub,
    onSurface = PorcelainDarkColors.ink,
    surfaceVariant = PorcelainDarkColors.hover,
    onSurfaceVariant = PorcelainDarkColors.ink2,
    outline = PorcelainDarkColors.lineStrong,
    outlineVariant = PorcelainDarkColors.line,
    error = PorcelainDarkColors.neg,
)

private val PasteCameraTypography = Typography(
    headlineSmall = DesignType.Title,
    titleLarge = DesignType.Title,
    titleMedium = DesignType.Section,
    bodyLarge = DesignType.Body,
    bodyMedium = DesignType.Body,
    labelLarge = DesignType.Label,
    labelMedium = DesignType.Label,
    labelSmall = DesignType.MonoCompact,
)

@Composable
fun PasteCameraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val porcelain = if (darkTheme) PorcelainDarkColors else PorcelainLightColors
    val colorScheme = if (darkTheme) PasteCameraDarkScheme else PasteCameraLightScheme

    CompositionLocalProvider(
        LocalPorcelainColors provides porcelain,
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PasteCameraTypography,
            content = content,
        )
    }
}

object PorcelainTheme {
    val colors: PorcelainColors
        @Composable get() = LocalPorcelainColors.current
}
