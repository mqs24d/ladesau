package de.ladesau.ui.car

import android.app.Application
import androidx.car.app.HandshakeInfo
import androidx.car.app.OnDoneCallback
import androidx.car.app.Screen
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestScreenManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ApplicationProvider
import de.ladesau.domain.model.*
import de.ladesau.domain.port.*
import de.ladesau.presentation.MyPreferences
import de.ladesau.presentation.MyTariffs
import de.ladesau.presentation.NearbyStations
import de.ladesau.ui.map.MapContent
import de.ladesau.ui.map.MarkerStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@Suppress("DEPRECATION")
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CarScreensTest(private val carApi: Int) {
    private val home = GeoPoint(53.14, 8.21)
    private val carContext = TestCarContext.createCarContext(ApplicationProvider.getApplicationContext())
        .apply { updateHandshakeInfo(HandshakeInfo("de.ladesau.test", carApi)) }
    private val hasOwnMap = carApi >= 7

    /** Was zuletzt an die eigene Karte ging. */
    private var onMap: MapContent? = null
    private var position: PositionResult = PositionResult.Found(home)
    private var stations = listOf(
        station("voll", 0.01, PointState.Occupied(OccupiedReason.CHARGING)),
        station("frei", 0.02, PointState.Free),
    )

    private var register = emptyList<Station>()

    /** Läuft vor jeder Antwort der Quelle, also wenn die vorige Etappe zu sehen ist. */
    private var beforeAnswer: () -> Unit = {}

    private fun station(id: String, north: Double, vararg states: PointState) = Station(
        StationId(id), Operator("EWE Go"), Address(id, "26121", "Oldenburg"), GeoPoint(home.latitude + north, home.longitude),
        states.mapIndexed { i, state ->
            ChargePoint(EvseId.of("$id$i"), listOf(Connector(PlugType.CCS, Power.kilowatts(150))), StatusReport(state, Instant.now().minusSeconds(1_830)))
        },
    )

    /** Dieselbe Station, deren Punkte nacheinander seit so vielen Minuten im selben Zustand sind. */
    private fun Station.since(vararg minutes: Long) = copy(
        chargePoints = chargePoints.mapIndexed { i, it ->
            it.copy(status = it.status.copy(since = Instant.now().minusSeconds(minutes[i] * 60 + 30)))
        },
    )

    private val preferences = MyPreferences(object : PreferencesStore {
        override suspend fun load() = Preferences()
        override fun save(preferences: Preferences) = Unit
    })
    private val nearby = NearbyStations(
        object : StationSource {
            override suspend fun stationsIn(area: SearchArea): StationSnapshot {
                beforeAnswer()
                return StationSnapshot(stations.within(area), area, Instant.now())
            }
            override suspend fun registeredIn(area: SearchArea): List<Station> {
                beforeAnswer()
                return register.within(area)
            }
            private fun List<Station>.within(area: SearchArea) = filter { area.center.distanceTo(it.position) <= area.radius }
        },
        object : PositionSource {
            override suspend fun currentPosition() = position
        },
        preferences,
    )

    /** Erfundene Preise. „Nord" betreibt die Säulen mit `DENOR`, „Süd" hat hier keine eigenen. */
    private fun tariff(name: String, own: Int, partner: IntRange, checkedOn: LocalDate = LocalDate.now()) = Tariff(
        TariffId(name), name, TariffProvider(name, if (name == "Nord") setOf(OperatorId("DENOR")) else emptySet()), Money(599),
        ownPrice = ChargingPrice(PriceRange.exactly(Money(own)), timeFee = null),
        partnerPrice = ChargingPrice(PriceRange(Money(partner.first), Money(partner.last)), TimeFee(Duration.ofHours(4), Money(10), Money(1_200))),
        check = PriceCheck(checkedOn, "https://example.org"),
    )
    private var offered = listOf(tariff("Nord", 52, 62..62), tariff("Süd", 44, 54..89))
    private val tariffs = MyTariffs(
        object : TariffSource { override suspend fun tariffs() = offered },
        object : TariffChoiceStore {
            override suspend fun load() = emptySet<TariffId>()
            override fun save(chosen: Set<TariffId>) = Unit
        },
    )

    private fun choose(vararg names: String) = runBlocking {
        tariffs.load()
        names.forEach { tariffs.choose(TariffId(it), true) }
    }

    /** Gibt den Ladepunkten Kennungen dieses Betreibers. */
    private fun Station.of(operator: String) =
        copy(chargePoints = chargePoints.mapIndexed { i, it -> it.copy(id = EvseId.of("$operator*E${id.value}$i")) })

    /** Ändert die Auswahl wie am Handy. Neu bewertet wird ohne neuen Abruf. */
    private fun prefer(change: Preferences.() -> Preferences) {
        preferences.change(change)
        if (nearby.state.value.overview != null) runBlocking { nearby.refresh() }
    }

    private fun refresh() = runBlocking { nearby.refresh(force = true) }
    private fun rows(screen: NearbyScreen) =
        itemList(screen.onGetTemplate())!!.items.map { it as Row }

    /** `null`, solange die Liste noch lädt. */
    private fun itemList(template: Template): ItemList? =
        if (hasOwnMap) {
            ((template as MapWithContentTemplate).contentTemplate as ListTemplate).singleList
        } else {
            (template as PlaceListMapTemplate).itemList
        }

    private fun stationScreen(id: String) = StationScreen(carContext, nearby, tariffs, StationId(id), onMap?.markers.orEmpty()) { onMap = it }

    /** Neben der eigenen Karte steckt der Inhalt in deren Vorlage. */
    private fun pane(screen: StationScreen): Pane {
        val template = screen.onGetTemplate()
        return ((if (hasOwnMap) (template as MapWithContentTemplate).contentTemplate else template) as PaneTemplate).pane
    }

    /** Drückt „Aktualisieren", so wie es die jeweilige Vorlage anbietet, und wartet auf die neue Liste. */
    private fun pressRefresh(screen: NearbyScreen) {
        val template = screen.onGetTemplate()
        val done = object : OnDoneCallback {}
        if (!hasOwnMap) {
            (template as PlaceListMapTemplate).onContentRefreshDelegate!!.sendContentRefreshRequested(done)
            ShadowLooper.idleMainLooper()
            return
        }
        val manager = carContext.getCarService(TestScreenManager::class.java)
        carContext.lifecycleOwner.mRegistry.currentState = Lifecycle.State.RESUMED
        manager.push(screen)
        val list = (template as MapWithContentTemplate).contentTemplate as ListTemplate
        list.header!!.endHeaderActions.single().onClickDelegate!!.sendClick(done)
        finishWork(manager.screensPushed.last())
        assertTrue("Der Zwischenbildschirm räumt sich weg", manager.screensRemoved.single() is RefreshScreen)
    }

    /** Lässt den Haupt-Thread laufen, bis der Bildschirm nichts mehr zu tun hat. Hängt an keiner Zeitgrenze. */
    private fun finishWork(screen: Screen) {
        val work = screen.lifecycleScope.coroutineContext.job
        while (work.children.any { it.isActive }) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(1)
        }
    }

    private fun titles(screen: NearbyScreen) = rows(screen).map { it.title.toString() }

    /** Ohne freie Aktualisierung gelten die strengeren Regeln. */
    private fun screen(refreshIsFree: Boolean = false) = NearbyScreen(carContext, nearby, tariffs, { onMap = it }) { refreshIsFree }

    @Test fun `Empfehlung steht oben, Dauer nur im Text`() {
        refresh()
        val rows = rows(screen())
        assertEquals(listOf("EWE Go · frei", "EWE Go · voll"), rows.map { it.title.toString() })
        assertEquals("Hinfahren · 1 frei", rows[0].texts[0].toString())
        assertEquals("0 von 1 frei", rows[1].texts[0].toString())
        assertTrue(rows[1].texts[1].toString().contains("längste Belegung 30 min"))
    }

    @Test fun `lange Namen gehen in mehreren Längen an Android Auto, die volle zuerst`() {
        val title = carContext.titleOf(station("Lange Straße 1", 0.001, PointState.Free))
        assertEquals("EWE Go · Lange Straße 1", title.toString())
        assertEquals(if (carApi >= 2) listOf("EWE Go · Lange Str. 1") else emptyList<String>(), title.variants.map { it.toString() })
    }

    @Test fun `automatisches Update lässt Titel und Reihenfolge stehen`() {
        refresh()
        val screen = screen()
        val before = titles(screen)
        stations = listOf(station("voll", 0.01, PointState.Free), station("frei", 0.02, PointState.Occupied(OccupiedReason.CHARGING)))
        refresh()
        assertEquals(before, titles(screen))
        assertFalse("Veraltete Empfehlung muss weg sein", rows(screen)[0].texts.any { "Hinfahren" in it.toString() })
    }

    @Test fun `ohne Freigabe erscheint die Bitte um den Standort`() {
        position = PositionResult.PermissionMissing
        refresh()
        val template = screen().onGetTemplate() as MessageTemplate
        assertEquals("Freigeben", template.actions.single().title.toString())
    }

    @Test fun `Detail zeigt Punkte einzeln oder zusammengefasst`() {
        stations = listOf(station("klein", 0.01, PointState.Free), station("groß", 0.02, *Array(8) { PointState.Occupied(OccupiedReason.BLOCKED) }))
        refresh()
        fun titlesOf(id: String) = pane(stationScreen(id)).rows.map { it.title.toString() }
        assertEquals(listOf("Punkt 1"), titlesOf("klein"))
        assertEquals(listOf("Belegung", "Belegt seit", "Leistung"), titlesOf("groß"))
    }

    @Test fun `Ladesau steht im Text und auf der Karte, Titel und Reihenfolge bleiben`() {
        val charging = PointState.Occupied(OccupiedReason.CHARGING)
        fun stationsSince(minutes: Long) = listOf(
            station("voll", 0.01, charging).since(minutes),
            station("teils", 0.02, charging, PointState.Free).since(minutes, minutes),
            station("weiter", 0.03, charging).since(5),
        )
        stations = stationsSince(59)
        refresh()
        val screen = screen()
        val before = titles(screen)
        assertFalse(rows(screen).any { "🐷" in it.texts.toString() })

        stations = stationsSince(60)
        refresh()
        assertEquals(before, titles(screen))
        val withPig = rows(screen).filter { "🐷" in it.texts.toString() }
        assertEquals("nur wo nichts frei ist", listOf("EWE Go · voll"), withPig.map { it.title.toString() })
        assertEquals("steht vorn und mit Dauer, sonst wird sie während der Fahrt gekürzt", "🐷 1 Std. 0 min", texts(withPig.single())[0])
        assertTrue(texts(withPig.single())[1].endsWith("150 kW · 0 von 1 frei"))
        if (hasOwnMap) assertEquals(listOf("voll"), onMap!!.markers.filter { it.hasOverstay }.map { it.station.value })
    }

    @Test fun `Ladesau steht im Detail an jedem Ladepunkt, ohne die Zeilentitel zu ändern`() {
        val charging = PointState.Occupied(OccupiedReason.CHARGING)
        stations = listOf(
            station("klein", 0.01, charging, PointState.Free).since(110, 5),
            station("groß", 0.02, *Array(8) { charging }).since(110, 70, 34, 6, 6, 6, 6, 6),
        )
        refresh()
        fun rowsOf(id: String) = pane(stationScreen(id)).rows
        assertEquals(listOf("Punkt 1", "Punkt 2"), rowsOf("klein").map { it.title.toString() })
        val short = "🐷 1 Std. 50 min"
        val long = "🐷 Ladesau seit 1 Std. 50 min"
        assertTrue(texts(rowsOf("klein")[0])[0].startsWith(if (hasOwnMap) short else long))
        assertEquals(listOf("Belegung", "Belegt seit", "Leistung"), rowsOf("groß").map { it.title.toString() })
        val occupiedFor = texts(rowsOf("groß")[1])
        if (hasOwnMap) assertEquals(short, occupiedFor.first())
        assertTrue(occupiedFor.last().startsWith("$long, 1 Std. 10 min · 34 min"))
    }

    /** Zweite Textzeile, wie sie im Auto steht: vorn die Entfernung, von Android Auto eingesetzt. */
    private fun secondLine(row: Row, distance: String = "3,2 km") = distance + texts(row)[1].drop(1).trimEnd()

    /** So viel bleibt während der Fahrt neben der Karte übrig. */
    private fun whileDriving(line: String) = line.take(17)

    @Test fun `ohne gewählten Tarif steht im Auto nichts zum Preis`() {
        stations = listOf(station("a", 0.01, PointState.Free).of("DE*NOR"))
        choose()
        refresh()
        assertTrue(texts(rows(screen()).single())[1].endsWith(" · 150 kW"))
        val pane = pane(stationScreen("a"))
        assertEquals(listOf("Punkt 1"), pane.rows.map { it.title.toString() })
    }

    @Test fun `das Auto zeigt nur die am Handy gewählten Betreiber`() {
        stations = listOf(
            station("nah", 0.01, PointState.Free).copy(operator = Operator("EnBW")),
            station("fern", 0.05, PointState.Free),
        )
        prefer { copy(operatorFilter = OperatorFilter(setOf("EWE Go"))) }
        refresh()
        val row = rows(screen()).single()
        assertTrue(row.title.toString(), row.title.toString().contains("EWE Go"))
        assertTrue(texts(row)[0].startsWith("Hinfahren"))
    }

    /** Freie Stationen an diesen Kilometern nach Norden, die in [preferred] betreibt „Muster". */
    private fun freeAt(kilometres: Iterable<Int>, preferred: Set<Int>) {
        stations = kilometres.map { km ->
            station("km$km", km / KM_PER_DEGREE, PointState.Free).let {
                it.copy(address = it.address.copy(street = "km$km"), operator = Operator(if (km in preferred) "Muster" else "EWE Go"))
            }
        }
    }

    @Test fun `ein bevorzugter Betreiber steht beim ersten Aufbau oben, auch wenn er sonst nicht in die Liste passte`() {
        freeAt(1..10, preferred = setOf(6))
        prefer { copy(preferredOperators = PreferredOperators(setOf("Muster"))) }
        refresh()
        val rows = rows(screen())
        assertEquals(6, kilometre(rows[0]))
        assertEquals("Hinfahren · 1 frei", texts(rows[0])[0])
        assertEquals("die anderen bleiben, nach Entfernung", listOf(1, 2, 3), rows.slice(1..3).map(::kilometre))
        assertEquals(1, rows.count { "Hinfahren" in texts(it)[0] })
    }

    @Test fun `bevorzugen am Handy ordnet die Liste im Auto sofort neu, auch im Stand`() {
        freeAt(1..4, preferred = setOf(3))
        refresh()
        val screen = screen()
        assertEquals(listOf(1, 2, 3, 4), rows(screen).map(::kilometre))
        prefer { copy(preferredOperators = PreferredOperators(setOf("Muster"))) }
        assertEquals(listOf(3, 1, 2, 4), rows(screen).map(::kilometre))
        assertEquals("Hinfahren · 1 frei", texts(rows(screen)[0])[0])
    }

    @Test fun `ist die Schrittgrenze erreicht, bittet bevorzugen nur ums Aktualisieren`() {
        freeAt(1..4, preferred = setOf(3))
        refresh()
        val screen = screen()
        rows(screen)
        fun prefer(vararg names: String) = prefer { copy(preferredOperators = PreferredOperators(names.toSet())) }
        prefer("Muster"); rows(screen)
        prefer(); rows(screen)
        prefer("Muster")
        assertEquals(listOf(1, 2, 3, 4), rows(screen).map(::kilometre))
        assertEquals("Aktualisieren ↻", texts(rows(screen)[0])[0])
        pressRefresh(screen)
        assertEquals(3, kilometre(rows(screen)[0]))
    }

    @Test fun `die Vorliebe gilt während der Fahrt nur unter den Stationen vor dir`() {
        freeAt(listOf(2, 8, 13, 17), preferred = setOf(2, 17))
        prefer { copy(preferredOperators = PreferredOperators(setOf("Muster"))) }
        val screen = screen(refreshIsFree = true)
        fun firstAt(km: Double): Int { driveTo(km); return kilometre(rows(screen)[0]) }
        assertEquals(2, firstAt(0.0))
        firstAt(2.6)
        assertEquals("km 2 liegt hinter dir, km 17 ist zu weit", 8, firstAt(4.6))
        listOf(7.1, 8.4).forEach(::firstAt)
        // Hinter dir liegt km 8 in 1,6 km, davon ist km 17 mehr als 5 km weiter weg. Vor dir zählt aber erst km 13.
        assertEquals(17, firstAt(9.6))
        assertFalse(rows(screen).any { kilometre(it) <= 8 && "Hinfahren" in texts(it)[0] })
    }

    @Test fun `ein sicherer Preis übersteht das Kürzen während der Fahrt`() {
        stations = listOf(station("a", 0.01, PointState.Free).of("DE*NOR"))
        choose("Nord")
        refresh()
        val row = rows(screen()).single()
        assertEquals("Hinfahren · 1 frei", texts(row)[0])
        assertEquals("3,2 km · 0,52 € Nord · 150 kW", secondLine(row))
        assertEquals("12,3 km · 0,52 €", whileDriving(secondLine(row, "12,3 km")).trimEnd())
    }

    @Test fun `gekürzt sieht kein unsicherer Preis wie ein fester aus`() {
        stations = listOf(station("fremd", 0.01, PointState.Free).of("DE*XYZ"))
        refresh()
        choose("Süd")
        val range = secondLine(rows(screen()).single())
        assertEquals("3,2 km · evtl. bis 0,89 € Süd, falls Partner · 150 kW", range)
        choose("Nord")
        val partner = secondLine(rows(screen()).single())
        assertEquals("3,2 km · evtl. 0,62 € Nord, falls Partner · 150 kW", partner)
        // Egal, wo gekürzt wird: Vor der ersten Ziffer des Preises steht immer der Vorbehalt.
        listOf(range, partner).forEach { assertTrue(it, whileDriving(it).startsWith("3,2 km · evtl. ")) }
    }

    @Test fun `auch ein veralteter Preis trägt den Vorbehalt vorn`() {
        offered = listOf(tariff("Nord", 52, 62..62, checkedOn = LocalDate.now().minusDays(61)))
        stations = listOf(station("a", 0.01, PointState.Free).of("DE*NOR"))
        choose("Nord")
        refresh()
        assertEquals("3,2 km · evtl. 0,52 € Nord, Preis evtl. veraltet · 150 kW", secondLine(rows(screen()).single()))
    }

    @Test fun `Preise ändern weder Titel, Reihenfolge, Empfehlung noch Status`() {
        val charging = PointState.Occupied(OccupiedReason.CHARGING)
        stations = listOf(
            station("sau", 0.01, charging).since(110).of("DE*NOR"),
            station("voll", 0.02, charging).since(30).of("DE*NOR"),
            station("teuer", 0.03, PointState.Free).of("DE*XYZ"),
            station("billig", 0.04, PointState.Free).of("DE*NOR"),
            station("register", 0.05, PointState.NotReported).of("BNETZA"),
        )
        refresh()
        val screen = screen()
        val before = rows(screen)
        choose("Nord", "Süd")
        val after = rows(screen)
        assertEquals(before.map { it.title.toString() }, after.map { it.title.toString() })
        assertEquals("erste Textzeile", before.map { texts(it)[0] }, after.map { texts(it)[0] })
        fun second(id: String) = secondLine(after.single { it.title.toString().endsWith("· $id") })
        assertEquals("3,2 km · 150 kW · 0 von 1 frei · 0,52 € Nord", second("sau"))
        assertEquals("3,2 km · 150 kW · längste Belegung 30 min · 0,52 € Nord", second("voll"))
        assertEquals("3,2 km · 150 kW · Preis unbekannt", second("register"))
    }

    @Test fun `Detail nennt Preis, Vorbehalt und Zeitgebühr, ohne einen Ladepunkt zu verdrängen`() {
        val limit = 4
        fun rowsOf(points: Int, operator: String, paneLimit: Int = limit): List<StationScreen.Line> {
            stations = listOf(station("s", 0.01, *Array(points) { PointState.Free }).of(operator))
            refresh()
            val station = nearby.state.value.overview!!.stations.single()
            return StationScreen.rows(station, tariffs.state.value.priceAt(station), paneLimit)
        }
        choose("Nord", "Süd")
        val few = rowsOf(3, "DE*XYZ")
        assertEquals(listOf("Punkt 1", "Punkt 2", "Punkt 3", "Preis"), few.map { it.title })
        assertEquals(
            listOf(
                "0,62 €/kWh, falls Partner · Nord",
                "Zeitgebühr ab 4 Std.: 0,10 €/min, höchstens 12,00 € · Evtl. günstiger: Süd 0,54 bis 0,89 €/kWh, falls Partner",
            ),
            few.last().texts,
        )
        val full = rowsOf(4, "DE*NOR")
        assertEquals(listOf("Punkt 1", "Punkt 2", "Punkt 3", "Punkt 4"), full.map { it.title })
        full.forEach { assertEquals(listOf("frei · CCS 150 kW", "0,52 €/kWh · Nord"), it.texts) }

        assertEquals(listOf("Belegung", "Belegt seit", "Leistung", "Preis"), rowsOf(8, "DE*NOR").map { it.title })
        val tight = rowsOf(8, "DE*NOR", paneLimit = 3)
        assertEquals(listOf("Belegung", "Belegt seit", "Leistung"), tight.map { it.title })
        assertEquals(listOf("bis 150 kW", "0,52 €/kWh · Nord"), tight.last().texts)
        // Baut auch als echte Vorlage: Android Auto prüft Zeilen und Texte beim Zusammensetzen.
        rowsOf(3, "DE*XYZ")
        assertTrue(pane(stationScreen("s")).rows.isNotEmpty())
    }

    @Test fun `neben der Karte stehen Status und Vorbehalt im Detail so weit vorn, dass sie das Kürzen überstehen`() {
        fun rowsOf(points: Int, operator: String, limit: Int): List<StationScreen.Line> {
            stations = listOf(station("s", 0.01, *Array(points) { PointState.Free }).of(operator))
            refresh()
            val station = nearby.state.value.overview!!.stations.single()
            return StationScreen.rows(station, tariffs.state.value.priceAt(station), limit, besideMap = true)
        }
        choose("Süd")
        val withPriceRow = rowsOf(1, "DE*XYZ", limit = 4)
        assertEquals(listOf("Punkt 1", "Preis"), withPriceRow.map { it.title })
        assertEquals(listOf("frei", "CCS 150 kW"), withPriceRow.first().texts)
        assertEquals("evtl. bis 0,89 € Süd, falls Partner", withPriceRow.last().texts.first())
        assertTrue("Die Zeitgebühr geht nicht verloren", withPriceRow.last().texts.last().startsWith("Zeitgebühr"))

        val priceAtPoint = rowsOf(4, "DE*XYZ", limit = 4)
        assertEquals("gleiche Titel wie ohne Karte", (1..4).map { "Punkt $it" }, priceAtPoint.map { it.title })
        assertTrue(priceAtPoint.first().texts[1].startsWith("evtl. bis 0,89 € Süd, falls Partner · CCS 150 kW · Zeitgebühr"))

        val unknown = rowsOf(4, "BNETZA", limit = 4)
        assertEquals("CCS 150 kW · Preis unbekannt", unknown.first().texts[1])
        assertEquals("evtl. bis 0,89 € Süd, falls Partner", rowsOf(8, "DE*XYZ", limit = 3).last().texts[1])
    }

    @Test fun `die Details heben die Station auf der eigenen Karte hervor und zurück gilt wieder die Liste`() {
        assumeTrue(hasOwnMap)
        stations = listOf(
            station("voll", 0.01, PointState.Occupied(OccupiedReason.CHARGING)),
            station("frei", 0.02, PointState.Free),
            station("unbekannt", 0.03, PointState.NotReported),
        )
        refresh()
        val list = screen()
        rows(list)
        val before = onMap!!
        assertTrue(before.markers.none { it.isHighlighted })

        val manager = carContext.getCarService(TestScreenManager::class.java)
        carContext.lifecycleOwner.mRegistry.currentState = Lifecycle.State.RESUMED
        manager.push(list)
        rows(list).single { it.title.toString().endsWith("unbekannt") }.onClickDelegate!!.sendClick(object : OnDoneCallback {})
        val details = manager.top as StationScreen
        pane(details)
        val marker = onMap!!.markers.first()
        assertEquals("unbekannt" to MarkerStatus.UNKNOWN, marker.station.value to marker.status)
        assertEquals("Nummer der Listenzeile", 3, marker.number)
        assertEquals("nur sie in der Mitte", listOf(marker.position), onMap!!.focus)
        assertEquals(listOf("unbekannt"), onMap!!.markers.filter { it.isHighlighted }.map { it.station.value })
        assertEquals("Die anderen bleiben zu sehen", before.markers.map { it.station }.toSet(), onMap!!.markers.map { it.station }.toSet())

        manager.pop()
        rows(manager.top as NearbyScreen)
        assertEquals(before, onMap)
    }

    @Test fun `eine Aktualisierung in den Details behält die Hervorhebung und zeigt überall den neuen Status`() {
        assumeTrue(hasOwnMap)
        refresh()
        rows(screen())
        val details = stationScreen("voll")
        val titles = pane(details).rows.map { it.title.toString() }
        val focus = onMap!!.focus
        stations = listOf(station("voll", 0.01, PointState.Free), station("frei", 0.02, PointState.OutOfService))
        refresh()
        assertEquals("sonst zählt es als Schritt", titles, pane(details).rows.map { it.title.toString() })
        assertEquals(focus, onMap!!.focus)
        assertEquals(listOf("voll" to MarkerStatus.FREE, "frei" to MarkerStatus.OUT_OF_SERVICE), onMap!!.markers.map { it.station.value to it.status })
        assertEquals(listOf(true, false), onMap!!.markers.map { it.isHighlighted })
        assertTrue("Dort ist nichts mehr frei", onMap!!.markers.none { it.isRecommended })

        stations = stations.take(1)
        refresh()
        pane(details)
        assertEquals("Was aus den Daten fällt, gilt als unbekannt", MarkerStatus.UNKNOWN, onMap!!.markers.last().status)
    }

    @Test fun `ohne eigene Karte bleiben die Details eine Seite ohne Karte`() {
        assumeTrue(!hasOwnMap)
        refresh()
        assertTrue(stationScreen("frei").onGetTemplate() is PaneTemplate)
        assertNull(onMap)
    }

    @Test fun `Liste füllt sich auf, wenn der größere Umkreis dazukommt`() {
        val all = stations
        stations = all.take(1)
        refresh()
        val screen = screen()
        assertEquals(1, titles(screen).size)
        stations = all
        refresh()
        assertEquals(2, titles(screen).size)
    }

    private fun texts(row: Row) = row.texts.map { it.toString() }

    /** Alle 5 km eine freie Station direkt an der Strecke nach Norden. */
    private fun stationsAlongTheRoad() {
        stations = (0..20).map { station("km${it * 5}", it * 5 / KM_PER_DEGREE, PointState.Free) }
            .map { it.copy(address = it.address.copy(street = it.id.value)) }
    }

    /** Eine Minute je Schritt. Wie OCPDB liefert die Quelle nur, was im Umkreis liegt. */
    private fun driveTo(km: Double) {
        position = PositionResult.Found(GeoPoint(home.latitude + km / KM_PER_DEGREE, home.longitude))
        refresh()
    }

    private fun kilometre(row: Row) = row.title.toString().substringAfter("km").toInt()

    @Test fun `45 Minuten Autobahn mit freier Aktualisierung, die Liste rückt mit`() {
        stationsAlongTheRoad()
        val screen = screen(refreshIsFree = true)
        var sortings = 0
        var before = emptyList<String>()
        for (minute in 0..45) {
            val here = minute * 2.0 // 120 km/h
            driveTo(here)
            val rows = rows(screen)
            assertFalse("Minute $minute: vorbei an ${rows[0].title}", kilometre(rows[0]) < here - 3)
            rows.filter { "Hinfahren" in texts(it)[0] }.forEach { assertTrue("Minute $minute", kilometre(it) >= here - 3) }
            assertTrue("Minute $minute: nächste Station fehlt", rows.any { kilometre(it) - here in 0.0..5.0 })
            if (titles(screen) != before) sortings++
            before = titles(screen)
        }
        assertTrue("$sortings Sortierungen in 45 Minuten", sortings in 10..23)
    }

    @Test fun `ohne freie Aktualisierung bleibt die Fahrt unter der Schrittgrenze und bittet ums Aktualisieren`() {
        stationsAlongTheRoad()
        val screen = screen()
        var steps = 0
        var before = emptyList<String>()
        for (minute in 0..45) {
            val here = minute * 2.0
            driveTo(here)
            val rows = rows(screen)
            if (titles(screen) != before) steps++
            before = titles(screen)
            val first = kilometre(rows[0])
            assertTrue("Minute $minute", first >= here - 3 || texts(rows[0])[0] == "Aktualisieren ↻")
            rows.filter { "Hinfahren" in texts(it)[0] }.forEach { assertTrue("Minute $minute", kilometre(it) >= here - 3) }
        }
        assertEquals("erste Liste und zwei Änderungen", 3, steps)
        assertTrue(rows(screen).drop(1).all { texts(it)[0] == "nicht im Umkreis" })

        pressRefresh(screen)
        assertEquals(90, kilometre(rows(screen)[0]))
        assertTrue("Hinfahren" in texts(rows(screen)[0])[0])
    }

    @Test fun `im Stand und bei kleinen Bewegungen springt nichts`() {
        stationsAlongTheRoad()
        val screen = screen(refreshIsFree = true)
        driveTo(2.4)
        val before = titles(screen)
        listOf(2.6, 2.9, 2.4, 3.1, 2.5).forEach { driveTo(it); assertEquals(before, titles(screen)) }
    }

    @Test fun `nach dem Umkehren liegt die Station wieder vor dir`() {
        stationsAlongTheRoad()
        val screen = screen(refreshIsFree = true)
        listOf(4.0, 6.0, 7.0).forEach { driveTo(it); rows(screen) }
        assertEquals(10, kilometre(rows(screen)[0]))
        listOf(6.5, 5.5, 4.5, 3.0, 1.0).forEach { driveTo(it); rows(screen) }
        assertEquals(0, kilometre(rows(screen)[0]))
        assertTrue("Hinfahren" in texts(rows(screen)[0])[0])
    }

    /** Dünn versorgt: eine Station nah, zwei im weiten Umkreis, eine nur im Register; auf der Strecke alle 10 km eine. */
    private fun thinlySupplied() {
        fun at(km: Int, state: PointState) = station("km$km", km / KM_PER_DEGREE, state)
            .let { it.copy(address = it.address.copy(street = "km$km")) }
        stations = listOf(at(2, PointState.Free)) + (10..100 step 10).map { at(it, PointState.Free) }
        register = (5..95 step 10).map { at(it, PointState.NotReported) }
    }

    /** Zeichnet wie Android Auto jede Etappe und merkt sich jeden neuen Listenstand. */
    private fun recordLists(screen: NearbyScreen): List<List<String>> {
        val lists = mutableListOf<List<String>>()
        fun draw() {
            val list = itemList(screen.onGetTemplate()) ?: return
            val titles = list.items.map { (it as Row).title.toString() }
            if (titles != lists.lastOrNull()) lists += titles
        }
        beforeAnswer = ::draw
        lastDraw = ::draw
        return lists
    }
    private var lastDraw: () -> Unit = {}

    @Test fun `Start in Etappen lässt ohne freie Aktualisierung noch eine Sortierung für die Fahrt übrig`() {
        thinlySupplied()
        val screen = screen()
        val lists = recordLists(screen)
        driveTo(0.0)
        lastDraw()
        assertEquals("Die nahe Station steht sofort da", 1, lists.first().size)
        assertEquals("nah und einmal aufgefüllt", 2, lists.size)
        assertEquals(listOf("km2", "km5", "km10", "km15", "km20"), lists.last().map { it.substringAfter("· ") })

        for (minute in 1..3) { driveTo(minute * 2.0); lastDraw() }
        assertEquals("sortiert von allein", 3, lists.size)
        assertEquals("km10", lists.last().first().substringAfter("· "))
        for (minute in 4..45) { driveTo(minute * 2.0); lastDraw() }
        assertEquals("bleibt unter der Schrittgrenze", 3, lists.size)
        assertEquals("Aktualisieren ↻", texts(rows(screen)[0])[0])
    }

    @Test fun `mit freier Aktualisierung erscheint jede Etappe sofort`() {
        thinlySupplied()
        val lists = recordLists(screen(refreshIsFree = true))
        driveTo(0.0)
        lastDraw()
        assertEquals(listOf(1, 3, 5), lists.map { it.size })
    }

    @Test fun `Register während der Fahrt ändert weder erste Zeile noch Empfehlung`() {
        thinlySupplied()
        val later = register
        register = emptyList()
        val screen = screen(refreshIsFree = true)
        listOf(0.0, 2.0, 4.0, 6.0).forEach { driveTo(it); rows(screen) }
        val before = rows(screen)
        register = later
        driveTo(6.0)
        val after = rows(screen)
        assertTrue("Register kommt dazu", after.size > before.size)
        assertEquals("km10", after[0].title.toString().substringAfter("· "))
        assertEquals(before[0].title.toString(), after[0].title.toString())
        assertEquals(texts(before[0]), texts(after[0]))
        // km 5 ist noch keinen Kilometer entfernt, zählt also nicht als vorbei. Nur km 2 liegt schon hinter dir.
        assertEquals(listOf(10, 5, 15, 20, 25, 2), after.map(::kilometre))
    }

    private fun shownIds(screen: NearbyScreen) = titles(screen).map { it.substringAfter("· ") }

    @Test fun `im Auto verdrängen Stationen ohne Status höchstens zwei andere`() {
        stations = (1..20).map { station("frei$it", 0.02 + it * 0.001, PointState.Free) }
        register = (1..5).map { station("register$it", it * 0.002, PointState.NotReported) }
        refresh()
        val shown = shownIds(screen())
        assertEquals("die Empfehlung bleibt oben", "frei1", shown.first())
        assertEquals("die nächsten zwei, nach Entfernung", listOf("register1", "register2"), shown.slice(1..2))
        assertTrue(shown.drop(3).isNotEmpty() && shown.drop(3).all { it.startsWith("frei") })
    }

    @Test fun `was sonst leer bliebe, füllen Stationen ohne Status auf`() {
        stations = listOf(station("frei", 0.02, PointState.Free))
        register = (1..4).map { station("register$it", it * 0.002, PointState.NotReported) }
        refresh()
        assertEquals(listOf("frei", "register1", "register2", "register3", "register4"), shownIds(screen()))
    }

    @Test fun `eine nahe Registerstation kommt auch in eine volle Liste und kostet dabei keine zusätzliche Sortierung`() {
        stations = (1..20).map { station("km$it", it / KM_PER_DEGREE, PointState.Free) }
            .map { it.copy(address = it.address.copy(street = it.id.value)) }
        register = listOf(station("nebenan", 0.001, PointState.NotReported))
        val screen = screen()
        val lists = recordLists(screen)
        driveTo(0.0)
        lastDraw()
        assertEquals(listOf("km1", "nebenan"), lists.last().take(2).map { it.substringAfter("· ") })
        assertEquals("nah und einmal aufgefüllt", 2, lists.size)
        // Danach springt im Stand nichts mehr, auch wenn das Register noch wächst.
        register = register + station("später", 0.002, PointState.NotReported)
        driveTo(0.0)
        lastDraw()
        assertEquals(2, lists.size)
        for (minute in 1..45) { driveTo(minute * 2.0); lastDraw() }
        assertEquals("bleibt unter der Schrittgrenze", 3, lists.size)
    }

    @Test fun `die eigene Karte zeigt jede Zeile mit derselben Nummer, am selben Ort und mit demselben Status`() {
        assumeTrue(hasOwnMap)
        stations = listOf(
            station("voll", 0.01, PointState.Occupied(OccupiedReason.CHARGING)),
            station("frei", 0.02, PointState.Free),
            station("defekt", 0.03, PointState.OutOfService),
            station("unbekannt", 0.04, PointState.NotReported),
        )
        refresh()
        val rows = rows(screen())
        val markers = onMap!!.markers
        assertEquals(listOf("frei", "voll", "defekt", "unbekannt"), rows.map { it.title.toString().substringAfter("· ") })
        assertEquals(listOf("frei", "voll", "defekt", "unbekannt"), markers.map { it.station.value })
        assertEquals(listOf(1, 2, 3, 4), markers.map { it.number })
        assertEquals(
            listOf(MarkerStatus.FREE, MarkerStatus.OCCUPIED, MarkerStatus.OUT_OF_SERVICE, MarkerStatus.UNKNOWN),
            markers.map { it.status },
        )
        assertEquals(listOf(true, false, false, false), markers.map { it.isRecommended })
        assertEquals(stations.associate { it.id to it.position }, markers.associate { it.station to it.position })
        assertEquals(home, onMap!!.ownPosition)
        assertTrue("Jede Zeile trägt ihre Markierung", rows.all { it.image != null })
    }

    @Test fun `die eigene Karte bleibt im Umkreis und zeigt Veraltetes als unbekannt`() {
        assumeTrue(hasOwnMap)
        stationsAlongTheRoad()
        val screen = screen()
        for (minute in 0..45) { driveTo(minute * 2.0); rows(screen) }
        assertTrue(rows(screen).drop(1).all { texts(it)[0] == "nicht im Umkreis" })
        assertTrue(onMap!!.markers.all { it.status == MarkerStatus.UNKNOWN && !it.isRecommended })
        assertTrue(onMap!!.focus.all { onMap!!.ownPosition.distanceTo(it).meters <= 20_100 })
    }

    @Test fun `die eigene Karte wählt nur dich, die Empfehlung und die nächsten Stationen ins Bild`() {
        assumeTrue(hasOwnMap)
        // Ein Drittel Kilometer Abstand, nur die sechste Station ist frei.
        stations = (1..6).map { station("s$it", it * 0.003, if (it == 6) PointState.Free else PointState.Occupied(OccupiedReason.CHARGING)) }
        refresh()
        val rows = rows(screen())
        assertEquals("Auf der Karte bleiben alle", rows.size, onMap!!.markers.size)
        val inView = listOf("s6", "s1", "s2", "s3", "s4").map { id -> stations.single { it.id.value == id }.position }
        assertEquals(listOf(home) + inView, onMap!!.focus)
    }

    @Test fun `Aktualisieren neben der eigenen Karte kostet keinen Schritt`() {
        assumeTrue(hasOwnMap)
        stationsAlongTheRoad()
        val manager = carContext.getCarService(TestScreenManager::class.java)
        val strict = screen()
        refresh()
        val header = { screen: NearbyScreen ->
            ((screen.onGetTemplate() as MapWithContentTemplate).contentTemplate as ListTemplate).header!!
        }
        val done = object : OnDoneCallback {}
        header(strict).endHeaderActions.single().onClickDelegate!!.sendClick(done)
        assertTrue("Umweg über einen Zwischenbildschirm", manager.screensPushed.single() is RefreshScreen)
        manager.reset()
        header(screen(refreshIsFree = true)).endHeaderActions.single().onClickDelegate!!.sendClick(done)
        assertTrue("Freie Aktualisierung braucht keinen Umweg", manager.screensPushed.isEmpty())
    }

    @Test fun `der Zwischenbildschirm fragt erst ab, wenn er auf dem Stapel liegt, und räumt sich dann weg`() {
        assumeTrue(hasOwnMap)
        val manager = carContext.getCarService(TestScreenManager::class.java)
        carContext.lifecycleOwner.mRegistry.currentState = Lifecycle.State.RESUMED
        manager.push(screen())
        var questions = 0
        beforeAnswer = { questions++ }

        val between = RefreshScreen(carContext, nearby) {}
        ShadowLooper.idleMainLooper()
        assertEquals("Ein fertiger Abruf könnte ihn hier noch nicht schließen", 0, questions)

        manager.push(between)
        finishWork(between)
        assertTrue(questions > 0)
        assertSame(between, manager.screensRemoved.single())
    }

    companion object {
        private const val KM_PER_DEGREE = 111.195

        /** 6: Googles Listenkarte. 7: Liste neben unserer eigenen Karte. Alle Regeln gelten für beide. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "Car-API {0}")
        fun carApis() = listOf(6, 7)
    }

    @Test fun `Filter lockern am Handy holt nahe Stationen sofort in die volle Liste`() {
        freeAt(1..12, preferred = (7..12).toSet())
        prefer { copy(operatorFilter = OperatorFilter(setOf("Muster"))) }
        refresh()
        val screen = screen(refreshIsFree = true)
        assertEquals(7, kilometre(rows(screen)[0]))
        prefer { copy(operatorFilter = OperatorFilter.ALL) }
        assertEquals(1, kilometre(rows(screen)[0]))
        assertEquals("Hinfahren · 1 frei", texts(rows(screen)[0])[0])
    }

    @Test fun `weniger Leistung am Handy ordnet die Liste im Auto neu`() {
        freeAt(1..12, preferred = emptySet())
        stations = stations.mapIndexed { i, it -> if (i < 6) it.withPower(50) else it }
        prefer { copy(need = ChargingNeed.DEFAULT.copy(minPower = Power.kilowatts(150))) }
        refresh()
        val screen = screen(refreshIsFree = true)
        assertEquals(7, kilometre(rows(screen)[0]))
        prefer { copy(need = ChargingNeed.DEFAULT) }
        assertEquals(1, kilometre(rows(screen)[0]))
    }

    private fun Station.withPower(kilowatts: Int) =
        copy(chargePoints = chargePoints.map { it.copy(connectors = listOf(Connector(PlugType.CCS, Power.kilowatts(kilowatts)))) })

    @Test fun `liegt die Empfehlung hinter dir, gilt sie für die nächste freie vor dir`() {
        freeAt(listOf(1, 8), preferred = emptySet())
        val screen = screen(refreshIsFree = true)
        listOf(0.0, 1.2, 2.5).forEach { driveTo(it); rows(screen) }
        val rows = rows(screen)
        assertEquals(listOf(8, 1), rows.map(::kilometre))
        assertEquals("Hinfahren · 1 frei", texts(rows[0])[0])
        assertFalse("Hinfahren" in texts(rows[1])[0])
    }
}
