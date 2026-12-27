package de.ladesau.domain.port

import de.ladesau.domain.model.Preferences

/** Anschluss für das Gedächtnis deiner Auswahl. Sie verlässt das Gerät nicht. */
public interface PreferencesStore {
    /** Was nie gewählt wurde oder nicht gespeichert wird, hat den Vorgabewert. */
    public suspend fun load(): Preferences

    /**
     * Kehrt sofort zurück, damit die Auswahl auch dann ankommt, wenn der Bildschirm gleich darauf verschwindet.
     * Der Ladebedarf wird bewusst nicht gespeichert.
     */
    public fun save(preferences: Preferences)
}
