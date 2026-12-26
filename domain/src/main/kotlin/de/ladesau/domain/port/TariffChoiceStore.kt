package de.ladesau.domain.port

import de.ladesau.domain.model.TariffId

/** Anschluss für das Gedächtnis der Tarifauswahl. Sie verlässt das Gerät nicht. */
public interface TariffChoiceStore {
    /** Leer, solange nichts gewählt wurde. */
    public suspend fun load(): Set<TariffId>

    /** Kehrt sofort zurück, damit die Auswahl auch dann ankommt, wenn der Bildschirm gleich darauf verschwindet. */
    public fun save(chosen: Set<TariffId>)
}
