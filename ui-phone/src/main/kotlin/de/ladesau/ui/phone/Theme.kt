package de.ladesau.ui.phone

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import de.ladesau.domain.rules.PointAssessment

// Jede Rolle ist gesetzt. Was fehlt, käme aus der lila Vorgabe von Material.
// Dynamische Farben nutzen wir bewusst nicht: Frei und Belegt sollen auf jedem Handy gleich aussehen.
internal val Light = lightColorScheme(
    primary = Color(0xFF0B5CA8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCEBF8),
    onPrimaryContainer = Color(0xFF12181D),
    inversePrimary = Color(0xFF8FC4F2),
    secondary = Color(0xFF3E5B74),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCEBF8),
    onSecondaryContainer = Color(0xFF12181D),
    tertiary = Color(0xFF3E5B74),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCEBF8),
    onTertiaryContainer = Color(0xFF12181D),
    background = Color(0xFFF4F6F8),
    onBackground = Color(0xFF12181D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF12181D),
    surfaceVariant = Color(0xFFE4E9ED),
    onSurfaceVariant = Color(0xFF4C5963),
    surfaceTint = Color(0xFF0B5CA8),
    inverseSurface = Color(0xFF283037),
    inverseOnSurface = Color(0xFFE4E9ED),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF6F7C86),
    outlineVariant = Color(0xFFC3CCD3),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD8DEE3),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4F6F8),
    surfaceContainer = Color(0xFFEEF1F4),
    surfaceContainerHigh = Color(0xFFE9EDF0),
    surfaceContainerHighest = Color(0xFFE4E9ED),
)

internal val Dark = darkColorScheme(
    primary = Color(0xFF8FC4F2),
    onPrimary = Color(0xFF0A2A45),
    primaryContainer = Color(0xFF123A5C),
    onPrimaryContainer = Color(0xFFE6F1FA),
    inversePrimary = Color(0xFF0B5CA8),
    secondary = Color(0xFFB4C9DB),
    onSecondary = Color(0xFF1B2F40),
    secondaryContainer = Color(0xFF123A5C),
    onSecondaryContainer = Color(0xFFE6F1FA),
    tertiary = Color(0xFFB4C9DB),
    onTertiary = Color(0xFF1B2F40),
    tertiaryContainer = Color(0xFF123A5C),
    onTertiaryContainer = Color(0xFFE6F1FA),
    background = Color(0xFF101417),
    onBackground = Color(0xFFE4E9ED),
    surface = Color(0xFF1B2126),
    onSurface = Color(0xFFE4E9ED),
    surfaceVariant = Color(0xFF283037),
    onSurfaceVariant = Color(0xFFA9B4BD),
    surfaceTint = Color(0xFF8FC4F2),
    inverseSurface = Color(0xFFE4E9ED),
    inverseOnSurface = Color(0xFF1B2126),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF87939C),
    outlineVariant = Color(0xFF3F4A52),
    surfaceBright = Color(0xFF323B42),
    surfaceDim = Color(0xFF101417),
    surfaceContainerLowest = Color(0xFF0C1013),
    surfaceContainerLow = Color(0xFF171C20),
    surfaceContainer = Color(0xFF1B2126),
    surfaceContainerHigh = Color(0xFF222930),
    surfaceContainerHighest = Color(0xFF283037),
)

@Composable
internal fun LadesauTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

/** Farbe trägt nie allein die Aussage, der Text steht immer daneben. */
@Composable
internal fun freeColor(): Color = if (isSystemInDarkTheme()) Color(0xFF7FD08A) else Color(0xFF1B6E2B)

@Composable
internal fun occupiedColor(): Color = if (isSystemInDarkTheme()) Color(0xFFF2B27A) else Color(0xFF9A4A00)

@Composable
internal fun colorOf(assessment: PointAssessment): Color = when (assessment) {
    PointAssessment.Free -> freeColor()
    is PointAssessment.Occupied -> occupiedColor()
    PointAssessment.OutOfService, is PointAssessment.Unclear -> MaterialTheme.colorScheme.onSurfaceVariant
}
