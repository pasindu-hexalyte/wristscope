package com.hexaapps.wristscope.core.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import com.hexaapps.wristscope.domain.models.AccentTheme

/** Colours carry measurement status; only [accent] is a matter of taste. */
@Immutable
data class InstrumentColors(
    val accent: Color = Color(0xFF00E5FF),
    val secondary: Color = Color(0xFF4C8DFF),
    val normal: Color = Color(0xFF55C98A),
    val warning: Color = Color(0xFFFFB627),
    val critical: Color = Color(0xFFFF4B4B),
    val text: Color = Color.White,
    val muted: Color = Color(0xFF9AA5B1),
    val faint: Color = Color(0xFF3A444E),
    val surface: Color = Color(0xFF14181D),
    val ivory: Color = Color(0xFFF1E6CC),
)

val LocalInstrumentColors = staticCompositionLocalOf { InstrumentColors() }

private fun AccentTheme.colors() = when (this) {
    AccentTheme.CYAN -> InstrumentColors()
    AccentTheme.BLUE -> InstrumentColors(accent = Color(0xFF6FA8FF), secondary = Color(0xFF00C2D9))
    AccentTheme.AMBER -> InstrumentColors(accent = Color(0xFFFFC46B), secondary = Color(0xFF6FA8FF))
    AccentTheme.GREEN -> InstrumentColors(accent = Color(0xFF7CF29A), secondary = Color(0xFF00C2D9))
}

@Composable
fun WristScopeTheme(accent: AccentTheme = AccentTheme.CYAN, content: @Composable () -> Unit) {
    val colors = accent.colors()
    val scheme = ColorScheme(
        primary = colors.accent,
        primaryDim = colors.accent,
        primaryContainer = colors.accent.copy(alpha = 0.22f).compositeOnBlack(),
        onPrimary = Color.Black,
        onPrimaryContainer = colors.accent,
        secondary = colors.secondary,
        onSecondary = Color.Black,
        surfaceContainerLow = Color(0xFF0E1114),
        surfaceContainer = colors.surface,
        surfaceContainerHigh = Color(0xFF20262D),
        onSurface = colors.text,
        onSurfaceVariant = colors.muted,
        outline = colors.faint,
        background = Color.Black,
        onBackground = colors.text,
        error = colors.critical,
        onError = Color.Black,
    )
    CompositionLocalProvider(LocalInstrumentColors provides colors) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

private fun Color.compositeOnBlack() = Color(red * alpha, green * alpha, blue * alpha)

/**
 * Lettering that belongs to an instrument face. It is sized relative to the dial, like print on a
 * real gauge, so it cannot collide with the scale; list text follows the user's font size instead.
 */
@Composable
fun faceText(size: Dp, color: Color, weight: FontWeight = FontWeight.Medium): TextStyle = TextStyle(
    color = color,
    fontSize = with(LocalDensity.current) { size.toSp() },
    fontWeight = weight,
    // Equal-width digits stop live values from jittering sideways.
    fontFeatureSettings = "tnum",
    textAlign = TextAlign.Center,
)
