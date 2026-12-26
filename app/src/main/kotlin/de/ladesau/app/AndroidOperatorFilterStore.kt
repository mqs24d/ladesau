package de.ladesau.app

import android.content.Context
import androidx.core.content.edit
import de.ladesau.domain.model.OperatorFilter
import de.ladesau.domain.port.OperatorFilterStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Merkt sich den Betreiberfilter in den Einstellungen der App. Von Sicherung und Übertragung ist er im Manifest ausgenommen. */
class AndroidOperatorFilterStore(private val context: Context) : OperatorFilterStore {
    private val preferences by lazy { context.getSharedPreferences("filter", Context.MODE_PRIVATE) }

    override suspend fun load(): OperatorFilter = withContext(Dispatchers.IO) {
        OperatorFilter(preferences.getStringSet(OPERATORS, null).orEmpty().toSet())
    }

    override fun save(filter: OperatorFilter) = preferences.edit { putStringSet(OPERATORS, filter.names) }

    private companion object {
        const val OPERATORS = "betreiber"
    }
}
