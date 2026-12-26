package de.ladesau.source.tariffs

import de.ladesau.domain.model.Tariff
import de.ladesau.domain.port.TariffSource
import de.ladesau.domain.port.TariffSourceException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Die Tarifliste, die in der App steckt. Sie ist auch ohne Netz da. */
public class BundledTariffSource : TariffSource {
    override suspend fun tariffs(): List<Tariff> = withContext(Dispatchers.IO) {
        val text = try {
            val file = BundledTariffSource::class.java.getResourceAsStream(FILE) ?: throw IOException("$FILE fehlt")
            file.bufferedReader().use { it.readText() }
        } catch (e: IOException) {
            throw TariffSourceException(e)
        }
        TariffListReader.read(text)
    }

    private companion object {
        const val FILE = "/de/ladesau/source/tariffs/tariffs.json"
    }
}
