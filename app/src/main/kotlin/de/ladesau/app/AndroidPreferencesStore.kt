package de.ladesau.app

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import de.ladesau.domain.model.OperatorFilter
import de.ladesau.domain.model.Preferences
import de.ladesau.domain.model.PreferredOperators
import de.ladesau.domain.port.PreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Merkt sich deine Auswahl in den Einstellungen der App. Von Sicherung und Übertragung ist sie im Manifest ausgenommen. */
class AndroidPreferencesStore(private val context: Context) : PreferencesStore {
    // Zwei Dateien, weil es früher zwei Speicher waren. So bleibt erhalten, was schon gewählt ist.
    private val filter by lazy { context.getSharedPreferences("filter", Context.MODE_PRIVATE) }
    private val preferred by lazy { context.getSharedPreferences("bevorzugt", Context.MODE_PRIVATE) }

    override suspend fun load(): Preferences = withContext(Dispatchers.IO) {
        Preferences(operatorFilter = OperatorFilter(filter.operators()), preferredOperators = PreferredOperators(preferred.operators()))
    }

    override fun save(preferences: Preferences) {
        filter.edit { putStringSet(OPERATORS, preferences.operatorFilter.names) }
        preferred.edit { putStringSet(OPERATORS, preferences.preferredOperators.names) }
    }

    private fun SharedPreferences.operators(): Set<String> = getStringSet(OPERATORS, null).orEmpty().toSet()

    private companion object {
        const val OPERATORS = "betreiber"
    }
}
