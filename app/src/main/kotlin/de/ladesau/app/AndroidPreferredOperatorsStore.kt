package de.ladesau.app

import android.content.Context
import androidx.core.content.edit
import de.ladesau.domain.model.PreferredOperators
import de.ladesau.domain.port.PreferredOperatorsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Merkt sich die bevorzugten Betreiber in den Einstellungen der App. Von Sicherung und Übertragung sind sie im Manifest ausgenommen. */
class AndroidPreferredOperatorsStore(private val context: Context) : PreferredOperatorsStore {
    private val preferences by lazy { context.getSharedPreferences("bevorzugt", Context.MODE_PRIVATE) }

    override suspend fun load(): PreferredOperators = withContext(Dispatchers.IO) {
        PreferredOperators(preferences.getStringSet(OPERATORS, null).orEmpty().toSet())
    }

    override fun save(preferred: PreferredOperators) = preferences.edit { putStringSet(OPERATORS, preferred.names) }

    private companion object {
        const val OPERATORS = "betreiber"
    }
}
