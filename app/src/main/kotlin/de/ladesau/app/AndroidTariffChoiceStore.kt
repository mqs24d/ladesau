package de.ladesau.app

import android.content.Context
import androidx.core.content.edit
import de.ladesau.domain.model.TariffId
import de.ladesau.domain.port.TariffChoiceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Merkt sich die Tarifauswahl in den Einstellungen der App. Von Sicherung und Übertragung ist sie im Manifest ausgenommen. */
class AndroidTariffChoiceStore(private val context: Context) : TariffChoiceStore {
    private val preferences by lazy { context.getSharedPreferences("tarife", Context.MODE_PRIVATE) }

    override suspend fun load(): Set<TariffId> = withContext(Dispatchers.IO) {
        preferences.getStringSet(CHOSEN, null).orEmpty().map(::TariffId).toSet()
    }

    override fun save(chosen: Set<TariffId>) = preferences.edit { putStringSet(CHOSEN, chosen.map { it.value }.toSet()) }

    private companion object {
        const val CHOSEN = "gewaehlt"
    }
}
