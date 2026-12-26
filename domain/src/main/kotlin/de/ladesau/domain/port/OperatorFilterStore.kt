package de.ladesau.domain.port

import de.ladesau.domain.model.OperatorFilter

/** Anschluss für das Gedächtnis des Betreiberfilters. Er verlässt das Gerät nicht. */
public interface OperatorFilterStore {
    /** [OperatorFilter.ALL], solange nichts gewählt wurde. */
    public suspend fun load(): OperatorFilter

    /** Kehrt sofort zurück, damit die Auswahl auch dann ankommt, wenn der Bildschirm gleich darauf verschwindet. */
    public fun save(filter: OperatorFilter)
}
