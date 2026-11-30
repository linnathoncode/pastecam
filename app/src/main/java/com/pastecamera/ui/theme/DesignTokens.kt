package com.pastecamera.ui.theme

// Portfolio Design System tokens (Porcelain Light/Dark + PasteCam Print Ink) and bundled fonts.

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pastecamera.R

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

val MartianMonoFontFamily = FontFamily(
    Font(R.font.martian_mono_regular, FontWeight.Normal),
    Font(R.font.martian_mono_regular, FontWeight.Medium),
)

@Immutable
data class PorcelainColors(
    val isDark: Boolean,
    val bg: Color,
    val sub: Color,
    val hover: Color,
    val line: Color,
    val lineStrong: Color,
    val ink: Color,
    val ink2: Color,
    val cta: Color,
    val accent: Color,
    val ctaPress: Color,
    val onCta: Color,
    val neg: Color,
    val signal: Color,
    val surfaceRim: Color,
    val pressBevelTopLeft: Color,
    val pressBevelBottomRight: Color,
    val pressCtaBevelTopLeft: Color,
    val pressCtaBevelBottomRight: Color,
    val printInkStopStart: Color,
    val printInkStopMid: Color,
    val printInkStopEnd: Color,
)

val PorcelainLightColors = PorcelainColors(
    isDark = false,
    bg = Color(0xFFFCFBF9),
    sub = Color(0xFFF4F2EC),
    hover = Color(0xFFEAE7DF),
    line = Color(0xFFE5E1D8),
    lineStrong = Color(0xFFD4CFC4),
    ink = Color(0xFF181A1F),
    ink2 = Color(0xFF515661),
    // Darker than the Print Ink accent so on-CTA labels clear WCAG AA (5.0:1 against onCta).
    cta = Color(0xFFA35A2D),
    accent = Color(0xFFB86532),
    ctaPress = Color(0xFF8E4E27),
    onCta = Color(0xFFFCFBF9),
    neg = Color(0xFFB8423A),
    signal = Color(0xFF87502F),
    surfaceRim = Color(0xCCFFFFFF),
    pressBevelTopLeft = Color(0x473D2F17),
    pressBevelBottomRight = Color(0xD4FFFFFF),
    pressCtaBevelTopLeft = Color(0x6B3E1A08),
    pressCtaBevelBottomRight = Color(0x5CFFE0C6),
    printInkStopStart = Color(0xFFD49B4B),
    printInkStopMid = Color(0xFFB86532),
    printInkStopEnd = Color(0xFF8C4420),
)

val PorcelainDarkColors = PorcelainColors(
    isDark = true,
    bg = Color(0xFF131518),
    sub = Color(0xFF191C20),
    hover = Color(0xFF22262C),
    line = Color(0xFF252930),
    lineStrong = Color(0xFF343A44),
    ink = Color(0xFFF0EFEA),
    ink2 = Color(0xFF9EA3AD),
    cta = Color(0xFF9A5328),
    accent = Color(0xFFD49B4B),
    ctaPress = Color(0xFF824725),
    onCta = Color(0xFFF6F7F8),
    neg = Color(0xFFDF6B62),
    signal = Color(0xFFFFC391),
    surfaceRim = Color(0x12FFFFFF),
    pressBevelTopLeft = Color(0x94000000),
    pressBevelBottomRight = Color(0x47FFFFFF),
    pressCtaBevelTopLeft = Color(0x99180A03),
    pressCtaBevelBottomRight = Color(0x33FFD4AE),
    printInkStopStart = Color(0xFFD49B4B),
    printInkStopMid = Color(0xFFB86532),
    printInkStopEnd = Color(0xFF8C4420),
)

object DesignRadii {
    val Control = 9.dp
    val Panel = 11.dp
    val Window = 15.dp
}

object DesignMotion {
    const val ControlMs = 120
    const val ToastMs = 150
    const val ScaleButton = 0.96f
    const val ScaleCompact = 0.94f

    // Flipbook's toast timings: a toast with a button stays longer, so there's time to read it and decide.
    const val ToastPlainMs = 4_500L
    const val ToastWithActionMs = 9_000L
}

object DesignType {
    val Title = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.17).sp,
    )
    val Section = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.12).sp,
    )
    val Body = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
    )
    val Label = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
    val Meta = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    )
    // Martian Mono scaled to 0.84x so wide tabular figures sit in step with Inter text.
    val Mono = TextStyle(
        fontFamily = MartianMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum",
    )
    val MonoCompact = TextStyle(
        fontFamily = MartianMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    )
}

val LocalPorcelainColors = staticCompositionLocalOf { PorcelainDarkColors }

/** True when the system animator scale is 0 (Settings > Accessibility > Remove animations). */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** Minimum touch target for every tappable control. */
val MinTouchTarget = 48.dp
