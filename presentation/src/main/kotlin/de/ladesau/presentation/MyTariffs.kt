package de.ladesau.presentation

import de.ladesau.domain.model.Tariff
import de.ladesau.domain.model.TariffId
import de.ladesau.domain.port.TariffChoiceStore
import de.ladesau.domain.port.TariffSource
import de.ladesau.domain.port.TariffSourceException
import de.ladesau.domain.rules.NearbyStation
import de.ladesau.domain.rules.StationPrice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Deine Tarife: was zur Auswahl steht und was du gewählt hast. Handy und Auto teilen sich **eine** Instanz.
 *
 * Bewusst getrennt von [NearbyStations]: Ohne Tarifliste fehlen nur die Preise, nie die Stationen.
 */
public class MyTariffs(private val source: TariffSource, private val store: TariffChoiceStore) {
    private val loading = Mutex()
    private val mutableState = MutableStateFlow(MyTariffsState())
    public val state: StateFlow<MyTariffsState> = mutableState.asStateFlow()

    /** Lädt Tarifliste und Auswahl. Sind sie schon da, passiert nichts. */
    public suspend fun load(): Unit = loading.withLock {
        if (state.value.available != null) return@withLock
        mutableState.value = try {
            MyTariffsState(available = source.tariffs(), chosen = store.load())
        } catch (_: TariffSourceException) {
            MyTariffsState(isListBroken = true)
        }
    }

    /** Wirkt sofort und bleibt gespeichert. */
    public fun choose(id: TariffId, isChosen: Boolean) {
        if (state.value.available == null) return // sonst ginge die gespeicherte Auswahl verloren
        store.save(mutableState.updateAndGet { it.copy(chosen = if (isChosen) it.chosen + id else it.chosen - id) }.chosen)
    }
}

/** Damit Oberflächen, die Android selbst startet, an die gemeinsame Instanz kommen. Die Application setzt es um. */
public interface MyTariffsProvider {
    public val myTariffs: MyTariffs
}

public data class MyTariffsState(
    /** `null`, solange die Liste nicht geladen oder unbrauchbar ist. */
    val available: List<Tariff>? = null,
    /** Kann Tarife nennen, die es in der Liste nicht mehr gibt. */
    val chosen: Set<TariffId> = emptySet(),
    val isListBroken: Boolean = false,
) {
    /** Die gewählten Tarife, die es noch gibt. */
    val mine: List<Tariff> = available.orEmpty().filter { it.id in chosen }

    /** `null`, wenn keine Preise gezeigt werden sollen, weil kein Tarif gewählt ist. */
    public fun priceAt(station: NearbyStation, today: LocalDate = LocalDate.now()): StationPrice? =
        StationPrice.of(station, mine, today)
}
