package de.ladesau.app

import android.app.Application
import de.ladesau.presentation.MyPreferences
import de.ladesau.presentation.MyPreferencesProvider
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.MyTariffsProvider
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.NearbyStationsProvider
import de.ladesau.presentation.StationSearch
import de.ladesau.presentation.StationSearchProvider
import de.ladesau.source.ocpdb.OcpdbStationSource
import de.ladesau.source.tariffs.BundledTariffSource

/** Steckt die Bausteine zusammen. Eine andere Datenquelle wird nur hier ausgetauscht. */
class LadesauApplication : Application(), NearbyStationsProvider, StationSearchProvider, MyPreferencesProvider, MyTariffsProvider {
    override val myPreferences: MyPreferences by lazy { MyPreferences(AndroidPreferencesStore(this)) }

    override val nearbyStations: NearbyStations by lazy {
        NearbyStations(
            stationSource = OcpdbStationSource(),
            positionSource = AndroidPositionSource(this),
            preferences = myPreferences,
        )
    }

    override val stationSearch: StationSearch by lazy { StationSearch(nearbyStations, myPreferences, elsewhereSource = OcpdbStationSource()) }

    override val myTariffs: MyTariffs by lazy { MyTariffs(BundledTariffSource(), AndroidTariffChoiceStore(this)) }
}
