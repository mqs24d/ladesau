package de.ladesau.presentation

import de.ladesau.domain.model.Preferences
import de.ladesau.domain.port.PreferencesStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Deine Auswahl. Handy, Auto und die Suche an anderer Stelle teilen sich **eine** Instanz.
 * [NearbyStations] liest sie nur. Eine neue Einstellung braucht deshalb nur ein Feld in [Preferences]
 * und einen Platz im [PreferencesStore].
 */
public class MyPreferences(private val store: PreferencesStore) {
    private val loading = Mutex()
    private val changing = Any()
    private var isLoaded = false

    /** Was du geändert hast, bevor die gespeicherte Auswahl da war. */
    private val early = mutableListOf<Preferences.() -> Preferences>()

    private val mutableState = MutableStateFlow(Preferences())
    public val state: StateFlow<Preferences> = mutableState.asStateFlow()

    /** Holt die gespeicherte Auswahl. Ist sie schon da, passiert nichts. */
    public suspend fun load(): Unit = loading.withLock {
        if (isLoaded) return@withLock
        val stored = store.load()
        synchronized(changing) {
            // Was du inzwischen selbst gewählt hast, geht vor, der Rest bleibt wie gespeichert.
            mutableState.value = early.fold(stored) { preferences, change -> preferences.change() }
            if (early.isNotEmpty()) store.save(mutableState.value)
            early.clear()
            isLoaded = true
        }
    }

    /** Wirkt sofort und bleibt gespeichert, soweit der [PreferencesStore] es vorsieht. */
    public fun change(change: Preferences.() -> Preferences): Unit = synchronized(changing) {
        val changed = mutableState.updateAndGet(change)
        // Vor dem Laden zu speichern würde überschreiben, was wir noch nicht kennen.
        if (isLoaded) store.save(changed) else early += change
    }
}

/** Damit das Handy an die gemeinsame Instanz kommt. Die Application setzt es um. */
public interface MyPreferencesProvider {
    public val myPreferences: MyPreferences
}
