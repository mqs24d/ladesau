package de.ladesau.source.tariffs

import kotlinx.serialization.Serializable

// Aufbau der Tarifliste. Verlässt dieses Modul nie.
// Felder ohne Vorgabewert müssen dastehen, notfalls als null: Vergessenes darf nicht als „kostenlos" gelten.

@Serializable
internal data class TariffListDto(val providers: List<ProviderDto>)

@Serializable
internal data class ProviderDto(val name: String, val operatorIds: List<String>, val tariffs: List<TariffDto>)

@Serializable
internal data class TariffDto(
    val id: String,
    val name: String,
    val monthlyFeeCents: Int,
    /** `null` = Preis unbekannt */
    val ownStations: PriceDto?,
    /** `null` = Preis unbekannt */
    val partnerStations: PriceDto?,
    /** Tag der Prüfung beim Anbieter, z. B. `2026-12-26` */
    val checkedOn: String,
    val sourceUrl: String,
)

@Serializable
internal data class PriceDto(
    val minCentsPerKwh: Int,
    val maxCentsPerKwh: Int,
    /** `null` = es gibt keine */
    val timeFee: TimeFeeDto?,
)

@Serializable
internal data class TimeFeeDto(
    val afterMinutes: Long,
    val centsPerMinute: Int,
    /** `null` = kein Höchstbetrag */
    val maxCents: Int?,
)
