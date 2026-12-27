package de.ladesau.ui.phone

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Breiter wären Zeilen auf Tablets mühsam zu lesen. */
private val READABLE_WIDTH = 640.dp

/**
 * Rahmen jeder Seite, von der es zurückgeht. Die Überschrift gehört in den Inhalt ([Title]): In der Leiste
 * würden lange Stationsnamen und große Schrift abgeschnitten.
 *
 * @param isFullWidth für Karten, alles andere bleibt auf breiten Bildschirmen lesbar schmal
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Page(onBack: () -> Unit, isFullWidth: Boolean = false, content: @Composable (PaddingValues) -> Unit) {
    val background = MaterialTheme.colorScheme.background
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), contentDescription = "Zurück") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = background),
            )
        },
        containerColor = background,
    ) { insets ->
        if (isFullWidth) content(insets) else Box(Modifier.widthIn(max = READABLE_WIDTH)) { content(insets) }
    }
}

/** Abstand des Inhalts vom Rand. Oben sorgt schon die Leiste für Luft. */
internal val PAGE_PADDING = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)

/** Überschrift einer Seite. TalkBack springt von Überschrift zu Überschrift. */
@Composable
internal fun Title(text: String, style: TextStyle = MaterialTheme.typography.headlineSmall) =
    Text(text, Modifier.semantics { heading() }, style = style, fontWeight = FontWeight.Bold)
