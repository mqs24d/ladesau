package de.ladesau.presentation

import de.ladesau.domain.model.*
import de.ladesau.domain.port.PreferencesStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class MyPreferencesTest {
    private val stored = Preferences(operatorFilter = OperatorFilter(setOf("EnBW")), preferredOperators = PreferredOperators(setOf("Nord")))
    private val saved = mutableListOf<Preferences>()
    private val mine = MyPreferences(object : PreferencesStore {
        override suspend fun load() = stored
        override fun save(preferences: Preferences) { saved += preferences }
    })

    @Test fun `jede Änderung wirkt sofort und wird gespeichert`() = runTest {
        mine.load()
        assertEquals(stored, mine.state.value)
        mine.change { copy(preferredOperators = PreferredOperators.NONE) }
        assertEquals(stored.copy(preferredOperators = PreferredOperators.NONE), mine.state.value)
        assertEquals(listOf(mine.state.value), saved)
    }

    @Test fun `was du vor dem Laden wählst, geht vor, ohne den Rest zu überschreiben`() = runTest {
        mine.change { copy(preferredOperators = preferredOperators.choose("Süd", true)) }
        assertTrue("noch kennen wir den gespeicherten Rest nicht", saved.isEmpty())
        mine.load()
        assertEquals(stored.operatorFilter, mine.state.value.operatorFilter)
        assertEquals(setOf("Nord", "Süd"), mine.state.value.preferredOperators.names)
        assertEquals(listOf(mine.state.value), saved)
    }

    @Test fun `ein zweites Laden setzt nichts zurück`() = runTest {
        mine.load()
        mine.change { copy(operatorFilter = OperatorFilter.ALL) }
        mine.load()
        assertEquals(OperatorFilter.ALL, mine.state.value.operatorFilter)
    }
}
