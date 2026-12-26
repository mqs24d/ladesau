package de.ladesau.domain.port

import de.ladesau.domain.model.GeoPoint

/** Anschluss für die eigene Position. */
public interface PositionSource {
    public suspend fun currentPosition(): PositionResult
}

public sealed interface PositionResult {
    public data class Found(val position: GeoPoint) : PositionResult

    public data object PermissionMissing : PositionResult

    public data object Unavailable : PositionResult
}
