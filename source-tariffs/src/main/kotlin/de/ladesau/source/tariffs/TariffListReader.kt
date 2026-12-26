package de.ladesau.source.tariffs

import de.ladesau.domain.model.ChargingPrice
import de.ladesau.domain.model.Money
import de.ladesau.domain.model.OperatorId
import de.ladesau.domain.model.PriceCheck
import de.ladesau.domain.model.PriceRange
import de.ladesau.domain.model.Tariff
import de.ladesau.domain.model.TariffId
import de.ladesau.domain.model.TariffProvider
import de.ladesau.domain.model.TimeFee
import de.ladesau.domain.port.TariffSourceException
import kotlinx.serialization.json.Json
import java.time.DateTimeException
import java.time.Duration
import java.time.LocalDate

/** Übersetzt den Text einer Tarifliste in unsere Begriffe. Woher der Text kommt, ist hier egal. */
internal object TariffListReader {
    private val json = Json { ignoreUnknownKeys = true }

    /** @throws TariffSourceException wenn irgendetwas nicht stimmt; eine halbe Liste gibt es nicht */
    fun read(text: String): List<Tariff> = try {
        val tariffs = json.decodeFromString<TariffListDto>(text).providers.flatMap(::tariffsOf)
        require(tariffs.distinctBy { it.id }.size == tariffs.size) { "Tarifkennung doppelt vergeben" }
        tariffs
    } catch (e: IllegalArgumentException) { // auch SerializationException
        throw TariffSourceException(e)
    } catch (e: DateTimeException) {
        throw TariffSourceException(e)
    }

    private fun tariffsOf(dto: ProviderDto): List<Tariff> {
        val provider = TariffProvider(dto.name, dto.operatorIds.map(::OperatorId).toSet())
        return dto.tariffs.map {
            Tariff(
                id = TariffId(it.id),
                name = it.name,
                provider = provider,
                monthlyFee = Money(it.monthlyFeeCents),
                ownPrice = it.ownStations?.let(::price),
                partnerPrice = it.partnerStations?.let(::price),
                check = PriceCheck(LocalDate.parse(it.checkedOn), it.sourceUrl),
            )
        }
    }

    private fun price(dto: PriceDto) = ChargingPrice(
        perKwh = PriceRange(Money(dto.minCentsPerKwh), Money(dto.maxCentsPerKwh)),
        timeFee = dto.timeFee?.let {
            TimeFee(Duration.ofMinutes(it.afterMinutes), Money(it.centsPerMinute), it.maxCents?.let(::Money))
        },
    )
}
