package de.ladesau.app

import android.app.Application
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.MyTariffsProvider
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.NearbyStationsProvider
import de.ladesau.presentation.StationSearch
import de.ladesau.presentation.StationSearchProvider
import de.ladesau.source.ocpdb.OcpdbStationSource
import de.ladesau.source.tariffs.BundledTariffSource

/** Steckt die Bausteine zusammen. Eine andere Datenquelle wird nur hier ausgetauscht. */
class LadesauApplication : Application(), NearbyStationsProvider, StationSearchProvider, MyTariffsProvider {
    override val nearbyStations: NearbyStations by lazy {
        NearbyStations(
            stationSource = OcpdbStationSource(),
            positionSource = AndroidPositionSource(this),
            operatorFilterStore = AndroidOperatorFilterStore(this),
            preferredOperatorsStore = AndroidPreferredOperatorsStore(this),
        )
    }

    override val stationSearch: StationSearch by lazy { StationSearch(nearbyStations, elsewhereSource = OcpdbStationSource()) }

    override val myTariffs: MyTariffs by lazy { MyTariffs(BundledTariffSource(), AndroidTariffChoiceStore(this)) }
}
