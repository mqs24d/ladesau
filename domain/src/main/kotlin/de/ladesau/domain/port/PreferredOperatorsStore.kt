package de.ladesau.domain.port

import de.ladesau.domain.model.PreferredOperators

/** Anschluss für das Gedächtnis der bevorzugten Betreiber. Sie verlassen das Gerät nicht. */
public interface PreferredOperatorsStore {
    /** [PreferredOperators.NONE], solange nichts gewählt wurde. */
    public suspend fun load(): PreferredOperators

    /** Kehrt sofort zurück, damit die Auswahl auch dann ankommt, wenn der Bildschirm gleich darauf verschwindet. */
    public fun save(preferred: PreferredOperators)
}
