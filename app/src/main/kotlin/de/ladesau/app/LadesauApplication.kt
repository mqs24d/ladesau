package de.ladesau.app

import android.app.Application
import de.ladesau.presentation.NearbyStations
import de.ladesau.presentation.NearbyStationsProvider
import de.ladesau.source.ocpdb.OcpdbStationSource

/** Steckt die Bausteine zusammen. Eine andere Datenquelle wird nur hier ausgetauscht. */
class LadesauApplication : Application(), NearbyStationsProvider {
    override val nearbyStations: NearbyStations by lazy {
        NearbyStations(
            stationSource = OcpdbStationSource(),
            positionSource = AndroidPositionSource(this),
        )
    }
}
