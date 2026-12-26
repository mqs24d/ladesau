package de.ladesau.ui.phone

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import de.ladesau.domain.rules.PointAssessment

private val Light = lightColorScheme(
    primary = Color(0xFF0B5CA8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBF8),
    onPrimaryContainer = Color(0xFF12181D),
    secondaryContainer = Color(0xFFDCEBF8),
    onSecondaryContainer = Color(0xFF12181D),
    background = Color(0xFFF4F6F8),
    surface = Color.White,
    onSurface = Color(0xFF12181D),
    onSurfaceVariant = Color(0xFF4C5963),
    surfaceContainerHighest = Color(0xFFE4E9ED),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FC4F2),
    primaryContainer = Color(0xFF123A5C),
    onPrimaryContainer = Color(0xFFE6F1FA),
    secondaryContainer = Color(0xFF123A5C),
    onSecondaryContainer = Color(0xFFE6F1FA),
    background = Color(0xFF101417),
    surface = Color(0xFF1B2126),
    onSurface = Color(0xFFE4E9ED),
    onSurfaceVariant = Color(0xFFA9B4BD),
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
