package de.ladesau.source.ocpdb

import de.ladesau.domain.model.Address
import de.ladesau.domain.model.ChargePoint
import de.ladesau.domain.model.Connector
import de.ladesau.domain.model.EvseId
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.OccupiedReason
import de.ladesau.domain.model.Operator
import de.ladesau.domain.model.PlugType
import de.ladesau.domain.model.PointState
import de.ladesau.domain.model.Power
import de.ladesau.domain.model.Station
import de.ladesau.domain.model.StationId
import de.ladesau.domain.model.StatusReport
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** Übersetzt OCPDB-Begriffe in unsere. Die einzige Stelle, die beide Sprachen spricht. */
internal object OcpdbTranslator {

    /** Ohne [isCurrent] ist der letzte Stand der Quelle zu alt: Was sie gemeldet hat, gilt dann als nicht gemeldet. */
    fun station(dto: LocationDto, isCurrent: Boolean): Station? {
        val points = dto.evses.mapNotNull { chargePoint(it, isCurrent) }
        if (points.isEmpty()) return null
        return Station(
            id = stationId(dto),
            operator = Operator(operatorName(dto)),
            address = Address(dto.address.orEmpty().trim(), dto.postalCode.orEmpty().trim(), dto.city.orEmpty().trim()),
            position = GeoPoint(dto.coordinates.lat, dto.coordinates.lon),
            chargePoints = points,
        )
    }

    /**
     * Beim Zusammenfügen gewinnt die alphabetisch erste Kennung. „register" steht hinter jeder Ziffer,
     * damit eine Live-Station ihre Kennung behält, wenn das Register später dazukommt.
     */
    private fun stationId(dto: LocationDto) =
        StationId(if (dto.source == OcpdbApi.REGISTER_SOURCE) "ocpdb:register:${dto.id}" else "ocpdb:${dto.id}")

    private fun chargePoint(dto: EvseDto, isCurrent: Boolean): ChargePoint? {
        val state = when (dto.status) {
            "AVAILABLE" -> PointState.Free
            "CHARGING" -> PointState.Occupied(OccupiedReason.CHARGING)
            "BLOCKED" -> PointState.Occupied(OccupiedReason.BLOCKED)
            "RESERVED" -> PointState.Occupied(OccupiedReason.RESERVED)
            "OUTOFORDER", "INOPERATIVE" -> PointState.OutOfService
            // Abgebaut oder noch nicht gebaut: Diesen Ladepunkt gibt es heute nicht.
            "REMOVED", "PLANNED" -> return null
            // UNKNOWN, STATIC (nur Registereintrag) und alles, was OCPDB künftig neu einführt.
            else -> PointState.NotReported
        }
        return ChargePoint(
            id = EvseId.of(dto.evseId?.takeIf { id -> id.any(Char::isLetterOrDigit) } ?: "ocpdb${dto.uid}"),
            connectors = dto.connectors.mapNotNull(::connector),
            status = if (isCurrent) StatusReport(state, dto.statusLastUpdated?.let(::instant)) else StatusReport(PointState.NotReported, since = null),
        )
    }

    private fun connector(dto: ConnectorDto): Connector? {
        val watts = dto.maxElectricPower ?: return null
        val plug = when (dto.standard) {
            "IEC_62196_T2_COMBO" -> PlugType.CCS
            "IEC_62196_T2" -> PlugType.TYPE_2
            "CHADEMO" -> PlugType.CHADEMO
            else -> PlugType.OTHER
        }
        return Connector(plug, Power(watts))
    }

    /** Manche Quellen melden statt eines Namens nur ihr Betreiberkürzel. */
    private fun operatorName(dto: LocationDto): String = when (dto.source) {
        "datex2_ewe" -> "EWE Go"
        "datex2_enbw" -> "EnBW"
        else -> dto.operator?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "Unbekannter Betreiber"
    }

    fun instant(raw: String): Instant? = try {
        OffsetDateTime.parse(raw).toInstant()
    } catch (_: DateTimeParseException) {
        null
    }
}
