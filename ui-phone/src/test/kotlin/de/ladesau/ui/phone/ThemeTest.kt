package de.ladesau.ui.phone

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mindestkontraste aus Googles „Core app quality": 4,5 für Text, 3 für Ränder und Symbole. */
class ThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun check(name: String, scheme: ColorScheme) = with(scheme) {
        val grounds = listOf(background, surface, primaryContainer, surfaceContainerHighest)
        for (ground in grounds) for (text in listOf(onSurface, onSurfaceVariant, primary)) {
            assertTrue("$name: $text auf $ground", contrast(text, ground) >= 4.5f)
        }
        for ((text, ground) in listOf(
            onPrimary to primary, onPrimaryContainer to primaryContainer, onSecondary to secondary,
            onSecondaryContainer to secondaryContainer, onError to error, onErrorContainer to errorContainer, inverseOnSurface to inverseSurface,
        )) assertTrue("$name: $text auf $ground", contrast(text, ground) >= 4.5f)
        assertTrue("$name: Rand auf dem Grund", contrast(outline, background) >= 3f)
    }

    @Test fun `Text und Ränder sind hell und dunkel gut zu erkennen`() {
        check("hell", Light)
        check("dunkel", Dark)
    }
}
