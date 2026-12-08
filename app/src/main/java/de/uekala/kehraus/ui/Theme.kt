package de.uekala.kehraus.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Ob gerade das dunkle Schema gilt. [KehrausTheme] setzt es nach der Systemeinstellung;
 * als State, damit alles neu zeichnet, wenn das System umschaltet.
 */
private var dunkel by mutableStateOf(true)

private fun farbe(imDunkeln: Long, imHellen: Long) = Color(if (dunkel) imDunkeln else imHellen)

// Die hellen Werte sind so gewählt, dass Text auf Bg und Surface mindestens 4,5:1 erreicht.
val Bg: Color get() = farbe(0xFF0E0F12, 0xFFF4F4F2)
val Surface: Color get() = farbe(0xFF17191E, 0xFFFFFFFF)
val SurfaceHigh: Color get() = farbe(0xFF20232A, 0xFFECEDEF)
val Accent: Color get() = farbe(0xFF4FD1C5, 0xFF0A6C65)
val TextMain: Color get() = farbe(0xFFF2F3F5, 0xFF1A1C20)
val TextDim: Color get() = farbe(0xFF9AA0AA, 0xFF596069)
val Track: Color get() = farbe(0xFF2A2D34, 0xFFD6D9DE)
val Bad: Color get() = farbe(0xFFFF5A5F, 0xFFC0262B)
val Warn: Color get() = farbe(0xFFFFC145, 0xFF8F5F00)

private fun dunklesSchema() = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF04201D),
    secondary = Accent,
    onSecondary = Color(0xFF04201D),
    background = Bg,
    onBackground = TextMain,
    surface = Surface,
    onSurface = TextMain,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = TextDim,
    surfaceContainer = Surface,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHigh,
    outline = Track,
    outlineVariant = Track,
    error = Bad,
    onError = Color(0xFF1A0303),
    secondaryContainer = Color(0xFF123733),
    onSecondaryContainer = Accent,
)

private fun hellesSchema() = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    secondary = Accent,
    onSecondary = Color.White,
    background = Bg,
    onBackground = TextMain,
    surface = Surface,
    onSurface = TextMain,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = TextDim,
    surfaceContainerLowest = Surface,
    surfaceContainerLow = Surface,
    surfaceContainer = Surface,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceHigh,
    outline = Color(0xFF7B818A),
    outlineVariant = Track,
    error = Bad,
    onError = Color.White,
    secondaryContainer = Color(0xFFD3F0ED),
    onSecondaryContainer = Accent,
)

@Composable
fun KehrausTheme(content: @Composable () -> Unit) {
    // Vor dem Inhalt setzen: die Farben oben lesen den Wert beim Zeichnen.
    dunkel = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dunkel) dunklesSchema() else hellesSchema(), content = content)
}
