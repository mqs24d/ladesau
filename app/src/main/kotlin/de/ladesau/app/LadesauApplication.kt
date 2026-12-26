package de.ladesau.app

import android.app.Application
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.MyTariffsProvider
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.NearbyStationsProvider
import de.ladesau.source.ocpdb.OcpdbStationSource
import de.ladesau.source.tariffs.BundledTariffSource

/** Steckt die Bausteine zusammen. Eine andere Datenquelle wird nur hier ausgetauscht. */
class LadesauApplication : Application(), NearbyStationsProvider, MyTariffsProvider {
    override val nearbyStations: NearbyStations by lazy {
        NearbyStations(
            stationSource = OcpdbStationSource(),
            positionSource = AndroidPositionSource(this),
            operatorFilterStore = AndroidOperatorFilterStore(this),
        )
    }

    override val myTariffs: MyTariffs by lazy { MyTariffs(BundledTariffSource(), AndroidTariffChoiceStore(this)) }
}
