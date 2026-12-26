package de.ladesau.domain.port

import de.ladesau.domain.model.Tariff

/** Anschluss für die Liste aller Tarife, die zur Auswahl stehen. */
public interface TariffSource {
    /** @throws TariffSourceException wenn keine brauchbare Tarifliste vorliegt */
    public suspend fun tariffs(): List<Tariff>
}

public class TariffSourceException(cause: Throwable) : Exception("Tarifliste unbrauchbar", cause)
