package de.ladesau.ui.phone

import de.ladesau.domain.model.ChargingNeed
import de.ladesau.domain.model.GeoPoint
import de.ladesau.domain.model.StationId

/** Was du auf der Startseite tun kannst, in Liste und Karte gleich. */
internal interface NearbyActions {
    fun open(id: StationId)
    fun goTo(menu: PageTrail.Menu)
    fun show(view: NearbyView)
    fun changeNeed(need: ChargingNeed)
    fun refresh()
    fun askForLocation()
    fun searchAt(place: GeoPoint)
    fun backToMe()
}
