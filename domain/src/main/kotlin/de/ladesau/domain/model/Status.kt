package de.ladesau.domain.model

import java.time.Instant

/** Was die Quelle über einen Ladepunkt **meldet**. Eine Tatsachenmeldung, noch keine Bewertung. */
public data class StatusReport(
    val state: PointState,
    /** Seit wann der Zustand gilt, falls die Quelle es meldet. */
    val since: Instant?,
)

public sealed interface PointState {
    public data object Free : PointState

    public data class Occupied(val reason: OccupiedReason) : PointState

    public data object OutOfService : PointState

    /** Die Quelle kennt den Zustand nicht. Das ist etwas anderes als „frei" oder „defekt". */
    public data object NotReported : PointState
}

public enum class OccupiedReason {
    /** Ein Auto lädt. */
    CHARGING,

    /** Belegt, ohne dass Strom fließt, z. B. fertig geladen. */
    BLOCKED,

    RESERVED,
}
