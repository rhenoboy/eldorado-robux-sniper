package com.mayankforge.robuxsniper.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mayankforge.robuxsniper.R

object Palette {
    val Ink = Color(0xFF050A14)
    val Navy = Color(0xFF0B1424)
    val Raised = Color(0xFF14213A)
    val Line = Color(0xFF22324F)
    val Text = Color(0xFFE6EDF7)
    val Muted = Color(0xFF93A5C1)
    val Signal = Color(0xFF3DDC97)
    val SignalDeep = Color(0xFF22A873)
    val SignalWash = Color(0xFF0C2A26)
    val Amber = Color(0xFFF2B84B)
    val Red = Color(0xFFFF7A7A)
}

private val Plex = FontFamily(
    Font(R.font.plex_sans_regular, FontWeight.Normal),
    Font(R.font.plex_sans_medium, FontWeight.Medium),
    Font(R.font.plex_sans_semibold, FontWeight.SemiBold),
)

/** Prices and quantities use fixed-width digits so columns line up and changes are easy to spot. */
val Figures = FontFamily(
    Font(R.font.plex_mono_medium, FontWeight.Medium),
    Font(R.font.plex_mono_semibold, FontWeight.SemiBold),
)

private fun plex(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Plex, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

fun figures(size: Int, weight: FontWeight = FontWeight.Medium) =
    TextStyle(fontFamily = Figures, fontSize = size.sp, lineHeight = (size * 1.25).sp, fontWeight = weight)

private val type = Typography(
    headlineSmall = plex(24, 30, FontWeight.SemiBold),
    titleLarge = plex(21, 28, FontWeight.SemiBold),
    titleMedium = plex(18, 24, FontWeight.SemiBold),
    titleSmall = plex(16, 22, FontWeight.Medium),
    bodyLarge = plex(17, 24),
    bodyMedium = plex(15, 21),
    bodySmall = plex(14, 19),
    labelLarge = plex(16, 20, FontWeight.SemiBold),
    labelMedium = plex(13, 17, FontWeight.Medium),
    labelSmall = plex(12, 16, FontWeight.Medium),
)

private val colors = darkColorScheme(
    primary = Palette.Signal,
    onPrimary = Palette.Ink,
    primaryContainer = Palette.SignalWash,
    onPrimaryContainer = Palette.Signal,
    secondary = Palette.Signal,
    onSecondary = Palette.Ink,
    secondaryContainer = Palette.SignalWash,
    onSecondaryContainer = Palette.Signal,
    tertiary = Palette.Amber,
    background = Palette.Ink,
    onBackground = Palette.Text,
    surface = Palette.Ink,
    onSurface = Palette.Text,
    surfaceVariant = Palette.Raised,
    onSurfaceVariant = Palette.Muted,
    surfaceContainerLowest = Palette.Ink,
    surfaceContainerLow = Palette.Navy,
    surfaceContainer = Palette.Navy,
    surfaceContainerHigh = Palette.Raised,
    surfaceContainerHighest = Palette.Raised,
    outline = Color(0xFF5B6E8E),
    outlineVariant = Palette.Line,
    error = Palette.Red,
    onError = Palette.Ink,
)

@Composable
fun SniperTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
