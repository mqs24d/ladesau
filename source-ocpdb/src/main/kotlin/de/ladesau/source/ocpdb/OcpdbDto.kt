package de.ladesau.source.ocpdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Abbild der OCPDB-Antwort, nur mit den Feldern, die wir lesen. Verlässt dieses Modul nie.

@Serializable
internal data class LocationsDto(
    val items: List<LocationDto>,
    @SerialName("total_count") val totalCount: Int,
) {
    val isCut: Boolean get() = totalCount > items.size
}

@Serializable
internal data class LocationDto(
    val id: String,
    val source: String,
    val address: String? = null,
    @SerialName("postal_code") val postalCode: String? = null,
    val city: String? = null,
    val coordinates: CoordinatesDto,
    val operator: OperatorDto? = null,
    val evses: List<EvseDto> = emptyList(),
)

@Serializable
internal data class SourcesDto(val items: List<SourceDto>)

@Serializable
internal data class SourceDto(
    val uid: String,
    /** Veröffentlichung der letzten Lieferung, siehe [OcpdbDeliveries]. */
    @SerialName("realtime_data_updated_at") val realtimeDataUpdatedAt: String? = null,
)

@Serializable
internal data class CoordinatesDto(val lat: Double, val lon: Double)

@Serializable
internal data class OperatorDto(val name: String? = null)

@Serializable
internal data class EvseDto(
    @SerialName("evse_id") val evseId: String? = null,
    val uid: String,
    val status: String? = null,
    @SerialName("status_last_updated") val statusLastUpdated: String? = null,
    val connectors: List<ConnectorDto> = emptyList(),
)

@Serializable
internal data class ConnectorDto(
    val standard: String? = null,
    /** Watt */
    @SerialName("max_electric_power") val maxElectricPower: Int? = null,
)
