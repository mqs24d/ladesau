# Ladesau: Begriffe und Bausteine

Dieses Dokument sagt, was unsere Wörter bedeuten und welcher Baustein was darf. Ziele und Phasen stehen in [PLAN.md](PLAN.md).

## 1. Begriffe

Jeder Begriff hat genau eine Bedeutung und genau einen Namen im Code.

### Drei Ebenen, die wir nie vermischen

| Ebene | Frage | Beispiel | Im Code |
|---|---|---|---|
| **Meldung** | Was sagt die Quelle? | „CHARGING seit 11:38 Uhr" | `StatusReport` |
| **Einschätzung** | Was halten wir davon, jetzt? | „lädt seit 34 min" oder „Ladesau seit 1 Std. 50 min" | `PointAssessment`, `Availability` |
| **Empfehlung** | Was solltest du tun? | „Hinfahren" | `Recommendation` |

Eine Meldung ändert sich nur durch neue Daten, eine Einschätzung auch durch Zeitablauf. Deshalb wird die Dauer nie gespeichert, sondern immer berechnet.

### Dinge in der Welt

```
Betreiber ──betreibt──▶ Ladestation ──hat 1..n──▶ Ladepunkt ──hat 0..n──▶ Stecker
Operator                Station                   ChargePoint             Connector
                                                      │
                                                      └─hat 1─▶ Meldung (StatusReport)
```

| Begriff | Code | Bedeutung |
|---|---|---|
| Ladestation | `Station` | Ort, an dem **ein** Betreiber Ladepunkte anbietet. Einträge desselben Betreibers im Umkreis von 50 m gelten als eine Station, bei gleicher Adresse bis 250 m. |
| Ladepunkt | `ChargePoint` | Lädt genau **ein** Auto zur selben Zeit, egal wie viele Stecker er hat. „Frei" wird immer in Ladepunkten gezählt. |
| Stecker | `Connector` | Anschluss mit Steckertyp und Höchstleistung. Manche Quellen melden keinen. |
| Registerstation | `StationSource.registeredIn` | Eintrag aus dem amtlichen Ladesäulenregister, immer ohne Live-Status. In die Liste kommt er nur, wenn keine Live-Station dieselbe Säule beschreibt (`RegisterSupplement`). |
| EVSE-Kennung | `EvseId` | Weltweit eindeutige Nummer eines Ladepunkts, unabhängig von der Schreibweise. |
| Betreiber | `Operator` | Ihm gehört die Säule, er meldet den Status. |

### Deine Sicht

| Begriff | Code | Bedeutung |
|---|---|---|
| Ladebedarf | `ChargingNeed` | Mindestleistung und Stecker deines Autos |
| passend | `ChargingNeed.isMetBy` | Leistung **und** Stecker stimmen am selben Anschluss |
| Station in der Nähe | `NearbyStation` | Station mit Entfernung und nur den passenden Ladepunkten |
| Lage im Umkreis | `NearbyOverview` | alle Stationen in der Nähe und höchstens eine Empfehlung |
| Suchort | `SearchState.place` | Stelle, die du auf der Karte wählst, um dort statt um dich herum zu suchen. Entfernungen und Empfehlung gelten dann ab dort. |
| hervorgehobene Station | `StationMarker.isHighlighted` | Die Station, um die es auf der Karte gerade geht: am Handy die, die du dir aus den Details zeigen lässt, im Auto die mit den geöffneten Details. Hat nichts mit der Empfehlung zu tun. |
| Deine Auswahl | `Preferences` | Ladebedarf, Betreiberfilter und bevorzugte Betreiber zusammen. Tarife gehören nicht dazu, sie ändern an den Stationen nichts. |
| Betreiberfilter | `OperatorFilter` | Nur Stationen dieser Betreiber willst du sehen. Eine Vorliebe, deshalb getrennt vom Ladebedarf, der beschreibt, was ein Ladepunkt können muss. |
| Bevorzugte Betreiber | `PreferredOperators` | Ist bei ihnen etwas frei, werden sie zuerst empfohlen. Anders als der Betreiberfilter blenden sie niemanden aus. |
| Ladesau 🐷 | `PointAssessment.Occupied.Overstay` | Belegung an einem Schnelllader, die deutlich länger dauert, als das Laden dort brauchen sollte. Gemeint ist die Belegung, nicht die Person. „Overstay" ist das übliche englische Wort für zu langes Stehen an der Säule. |

### Tarife und Preise

| Begriff | Code | Bedeutung |
|---|---|---|
| Tarif | `Tariff` | Preise, zu denen du mit einem Vertrag lädst, dazu Grundgebühr und Prüfdatum |
| Tarifanbieter | `TariffProvider` | Mit ihm hast du den Vertrag. Er kann selbst Säulen betreiben. |
| Betreiberkürzel | `OperatorId` | Land und Betreiber aus der EVSE-Kennung, z. B. `DEEWE`. Zeigt, ob die Säule dem Tarifanbieter gehört. |
| Preis | `ChargingPrice` | Preis je kWh, fest oder als Spanne (`PriceRange`), dazu eine Zeitgebühr (`TimeFee`), falls es eine gibt |
| Preis am Ladepunkt | `TariffPrice` | Was **ein** Tarif an **einem** Ladepunkt kostet, mit den Vorbehalten „falls Partner" und „evtl. veraltet" |
| Preisvergleich | `PriceComparison` | Der günstigste Preis aus deinen Tarifen und die, die günstiger sein könnten |
| Preis an der Station | `StationPrice` | Die Preisvergleiche aller passenden Ladepunkte. Einen gemeinsamen Preis gibt es nur, wenn sie übereinstimmen. |
| Deine Tarife | `MyTariffs` | Welche Tarife zur Auswahl stehen und welche du gewählt hast |

### Wörter, die leicht verwechselt werden

- **Betreiber und Tarifanbieter:** Dem einen gehört die Säule, mit dem anderen hast du den Vertrag. EnBW ist beides, trotzdem bleiben es zwei Begriffe: `Operator` und `TariffProvider`.
- **Unbekannt, unklar und außer Betrieb:** „Unbekannt" heißt, die Quelle meldet nichts, oder ihr letzter Stand ist zu alt. „Unklar" schließt auch unglaubwürdige Meldungen ein. „Außer Betrieb" ist eine echte Meldung. Nichts davon zählt als frei oder belegt.
- **Belegt und lädt:** Belegt ist der Oberbegriff für lädt, blockiert und reserviert.
- **Ladesau und blockiert:** „Blockiert" (`OccupiedReason.BLOCKED`) meldet die Quelle: belegt, ohne dass Strom fließt. „Ladesau" schließen wir aus Dauer und Leistung. Ob das Auto noch lädt, wissen wir dabei nicht.
- **Unsere Station und die „Location" von OCPDB:** Manche Quellen melden jeden Ladepunkt als eigene Location. Zusammengefügt wird in `StationAssembler`.
- **OCPDB und die Quellen dahinter:** OCPDB sammelt die Meldungen vieler Quellen, etwa `datex2_enbw`. Eine davon kann stehenbleiben, während OCPDB selbst einwandfrei antwortet.
- **Live-Station und Registerstation:** Die eine kommt aus einer Quelle, die Status melden kann, die andere nur aus dem Register. Auch eine Live-Station kann gerade „Status unbekannt" zeigen.

- **Kein Preis und „Preis unbekannt":** Ohne gewählten Tarif steht nirgends ein Preis, auch kein unbekannter. „Preis unbekannt" heißt: Du hast Tarife gewählt, aber für diese Säule lässt sich keiner bestimmen.

- **Betreiberfilter und bevorzugte Betreiber:** Der Filter entscheidet, was du siehst, die Vorliebe nur, was empfohlen wird. Der Filter wirkt zuerst: Einen ausgeblendeten Betreiber empfehlen wir nie, auch keinen bevorzugten.

## 2. Bausteine

```
                    ┌───────── app ─────────┐          steckt alles zusammen
                    ▼           ▼           ▼
                ui-phone     ui-car    source-ocpdb    austauschbar
                    │           │      source-tariffs
                    └─────┬─────┘           │
                   ┌──────┴──────┐          │
                   ▼             ▼          │
                ui-map     presentation     │          Karte │ gemeinsamer Zustand, Wortlaut
                   └──────┬──────┴──────────┘
                          ▼
                       domain                          Begriffe, Regeln, Anschlüsse
```

| Baustein | Aufgabe | Kennt | Android? |
|---|---|---|---|
| `domain` | Begriffe (`model`), Regeln (`rules`), Anschlüsse nach außen (`port`) | nichts | nein |
| `source-ocpdb` | holt OCPDB-Daten und übersetzt sie in unsere Begriffe | `domain` | nein |
| `source-tariffs` | liest die mitgelieferte Tarifliste (`tariffs.json`) | `domain` | nein |
| `presentation` | hält die Lage um dich herum und am Suchort, deine Auswahl und deine Tarife, enthält alle gemeinsamen Formulierungen | `domain` | nein |
| `ui-map` | Karte mit Markierungen, eigenem Standort und Quellenangabe; einziger Ort, der MapLibre und den Kartenanbieter kennt | `domain` | ja |
| `ui-phone` | Handy-Oberfläche mit Compose | `presentation`, `ui-map` | ja |
| `ui-car` | Android-Auto-Oberfläche | `presentation`, `ui-map` | ja |
| `app` | verbindet die Bausteine, liefert den Standort, speichert deine Auswahl und deine Tarife | alle | ja |

**Die Noppen** sind `StationSource`, `PositionSource`, `TariffSource`, `TariffChoiceStore` und `PreferencesStore`. Wer sie erfüllt, lässt sich einstecken. Getauscht wird nur in `LadesauApplication`.

### Regeln

1. Pfeile zeigen nur nach unten. Gradle erzwingt das: Was nicht als Abhängigkeit eingetragen ist, lässt sich nicht benutzen.
2. Bausteine auf gleicher Höhe kennen sich nicht. Handy und Auto teilen nur `presentation` und `ui-map`. Was ein Baustein nach außen zeigt, ist ausdrücklich `public` (`explicitApi`), alles andere `internal`.
3. OCPDB-Wörter wie `OUTOFORDER` kommen außerhalb von `source-ocpdb` nicht vor.
4. Oberflächen rechnen und urteilen nicht, sie zeigen nur an.
5. Ein neuer Baustein entsteht erst, wenn er gebraucht wird, nicht auf Vorrat.

### Wo Neues hingehört

| Vorhaben | Ort |
|---|---|
| Tarifliste nachladen | in `source-tariffs`; `TariffListReader` liest den Text, egal woher er kommt |
| Warteprognose | Regel in `domain`, neuer Anschluss für die Statistikdatei, neuer Baustein `source-statistics` |
| Weitere Einstellung für Stationen | Feld in `Preferences`, gespeichert im `PreferencesStore`, wirken lassen in `NearbyOverview` |
| Weitere Seite am Handy | `PageTrail` |
| Empfehlung „Warten" | weitere Art von `Recommendation` in `domain` |
| Weitere Datenquelle | neuer Baustein neben `source-ocpdb` |
| Anderer Kartenanbieter | `BaseMap` in `ui-map` |

## 3. Festlegungen

- **Eine gemeinsame Instanz** von `NearbyStations` für Handy und Auto: gleicher Stand, keine doppelten Abrufe. Abgerufen wird höchstens alle 45 Sekunden, außer du aktualisierst selbst.
- **Eine gemeinsame Auswahl:** `MyPreferences` ist die einzige Stelle, die deine Auswahl hält und ändert. `NearbyStations` liest sie nur und bewertet neu, sobald sie sich ändert, abseits des Haupt-Threads und ohne neuen Abruf. Welche Auswahl in einer Lage steckt, sagt `NearbyOverview.preferences`.
- **Suche an anderer Stelle:** Gibt es nur am Handy (`StationSearch`). Der Suchort bekommt eine eigene Instanz von `NearbyStations` und eine eigene Quelle, das Auto zeigt deshalb weiter deine Umgebung. Deine Auswahl gilt für beide. Aktuell gehalten wird am Handy nur, was gerade zu sehen ist. „Hier suchen" erscheint, wenn du die Karte selbst verschoben hast und ihre Mitte um mehr als ein Viertel des geladenen Umkreises vom Suchort oder von dir entfernt ist. „Mein Umkreis", „Zurück" und ein frischer Start der App führen wieder zu dir.
- **Erst nah, dann weit:** Beim ersten Abruf kommt zuerst der Umkreis von 5 km, danach bis zu 20 km. So steht schnell etwas auf dem Autodisplay.
- **Laden und nachtragen:** OCPDB braucht für einen ganzen Umkreis Sekunden, für Änderungen Bruchteile. `source-ocpdb` lädt deshalb einmal vollständig und fragt danach nur Änderungen ab. Neu geladen wird nach einem Ortswechsel und spätestens nach 15 Minuten.
- **Register ergänzt, stört nie:** Das Ladesäulenregister wird erst geladen, wenn die Live-Liste schon steht, und bleibt bis zu 24 Stunden im Arbeitsspeicher. Neu geladen wird nach einem Ortswechsel, nach einem Fehlschlag frühestens nach fünf Minuten. Ein Ausfall ist kein Problem, das die Oberfläche meldet.
- **Dieselbe Säule in Register und Live-Daten:** gleiche EVSE-Kennung, oder gleiche Leistungsklasse (unter/ab 50 kW) und höchstens 50 m Abstand, bei gleicher Adresse 250 m. Betreibernamen zählen nicht, sie unterscheiden sich zu oft. Begründung in [PLAN.md](PLAN.md), Abschnitt 2.
- **Unbekannter Status steht nach Entfernung:** Stationen, deren passende Ladepunkte alle unklar sind, stehen zwischen den anderen, am Handy blasser und immer mit dem Text „Status unbekannt". Empfohlen werden sie nie, auf der Handykarte liegen sie unter den anderen. Im Auto sind die Zeilen knapp: Dort verdrängen sie höchstens zwei andere Stationen (`PinnedOrder.MAX_UNKNOWN`), sonst leere Zeilen dürfen sie füllen. Einen Schalter zum Ausblenden gibt es nicht.
- **Dichte Gegenden:** Erst zählen, dann den Umkreis auf rund 250 Einträge verkleinern. Über 490 Einträgen begrenzt OCPDB die Abrufe. Gemeldet wird das tatsächlich abgedeckte Gebiet.
- **Haupt-Thread frei halten:** Lesen und Bewerten laufen im Hintergrund. Android Auto meldet sonst „App reagiert nicht".
- **Datenschutz:** Nur der auf rund 100 m gerundete Standort oder Suchort geht an OCPDB. Der Kartenanbieter bekommt keinen Standort, erfährt aber über die geladenen Kacheln die gezeigte Gegend und wie jeder Server die IP-Adresse.
- **Ausfall:** Der letzte Stand bleibt sichtbar, nach fünf Minuten aber ohne Empfehlung, auch während nach einer Pause neu geladen wird.
- **Stehengebliebene Quelle:** Ist der letzte Stand einer Quelle zu alt, übersetzt `source-ocpdb` ihre Ladepunkte als „nicht gemeldet" (`OcpdbDeliveries`). Bewertet wird je Quelle, eine Station aus zwei Quellen kann also teils bekannt sein. `domain` braucht dafür keinen neuen Begriff: Was dort als frei oder belegt ankommt, stammt aus einer Quelle, die noch liefert.
- **Wie lange eine Quelle schweigen darf:** ab 1.000 Einträgen 15 Minuten, bei halb so vielen doppelt so lange, höchstens 24 Stunden. OCPDB nennt nämlich meist die Veröffentlichung der letzten Lieferung, und viele Quellen liefern nur bei Änderungen. Ein großes Netz schweigt nie lange, eines mit drei Standorten schon. Die Werte sind aus einer Stichprobe abgeleitet und gesetzt, Begründung in [PLAN.md](PLAN.md), Abschnitt 2.
- **Quellenstand abfragen:** höchstens alle fünf Minuten, neben den Stationen her. Die Liste wartet darauf höchstens eine Sekunde länger. Verglichen wird mit der Uhr des Handys.
- **Quellenstand nicht abrufbar:** Die letzte Antwort gilt 15 Minuten weiter. Danach zählt nur, was die geladenen Daten belegen: Hat sich im Umkreis an einem Ladepunkt der Quelle gerade etwas geändert, gilt sie als aktuell, sonst ist ihr Status unbekannt. So bleiben aktive Quellen nutzbar, und kein alter Stand gilt auf Dauer als frisch.
- **Ab wann es eine Ladesau ist:** Ladepunkte ab 150 kW nach 60 Minuten, von 50 bis 149 kW nach 90 Minuten, darunter oder bei unbekannter Leistung nie. Ohne gemeldeten Beginn, bei reservierten Punkten und bei stehengebliebenen Quellen gibt es keine. Ist unser eigener Stand älter als fünf Minuten, auch nicht: Sonst würde im Funkloch allein durch Warten eine daraus. Die Werte sind gesetzt, nicht gemessen.
- **Unplausible Belegung:** Eine Ladesau zählt als belegt. Dauert eine Belegung am Schnelllader über 24 Stunden, ist sie unklar, denn dann hängt fast sicher die Meldung.
- **Wo die Ladesau steht:** Am Ladepunkt immer. In Liste und Karte nur, wenn an der Station nichts Passendes frei ist (`NearbyStation.longestOverstay`). Im Text steht das Schwein nie ohne Dauer. Die Liste im Auto kürzt auf „🐷 1 Std. 50 min" und stellt es in die erste Textzeile: Während der Fahrt kürzt Android Auto jeden Text nach einer Zeile, und „🐷 Ladesau seit 1 Std. 50 min" verlöre genau die Dauer. Auf der Karte sitzt es an der Ecke der Markierung, die Dauer steht in Liste und Details. Googles Listenkarte vor Car-API 7 kann es nicht zeigen, dort steht es nur im Text.
- **Reihenfolge im Auto:** Im Stand ändern automatische Updates nur Texte. Neu sortiert wird nach 5 km Fahrt, wenn du an der ersten Station vorbei bist oder sie wegfällt, wenn du am Handy Leistung, Betreiberfilter oder bevorzugte Betreiber änderst, um Lücken zu füllen und einmal, wenn der erste Abruf samt Register fertig ist (`PinnedOrder`).
- **Vorbei** heißt: Die Station ist über 1 km weg und du entfernst dich von ihr (`DrivenTrack`). Sie rückt im Auto ganz ans Ende und wird dort nicht mehr empfohlen, sondern die nächste freie vor dir.
- **Schrittgrenze:** Android Auto erlaubt fünf Schritte. Meldet es freie Aktualisierungen (`isAppDrivenRefreshEnabled`), zählt neu sortieren nicht dazu. Sonst füllt und ordnet sich die Liste nur einmal, wenn der erste Abruf samt Register fertig ist, und ändert sich insgesamt höchstens zweimal von allein. So bleibt mindestens eine Sortierung für die Fahrt. Danach bittet sie mit „Aktualisieren ↻" um einen Druck auf die Schaltfläche. Der kostet nie einen Schritt: Neben der eigenen Karte führt er ohne freie Aktualisierung kurz über `RefreshScreen`, denn nach einem „Zurück" darf die Liste beliebig anders aussehen.
- **Eigene oder fremde Säule:** Das entscheidet nur das Betreiberkürzel, nie der Betreibername. Ohne Kürzel, etwa bei Ersatzkennungen aus dem Register, ist der Preis unbekannt.
- **Günstigster Preis:** Ein sicher geltender Preis geht vor „falls Partner", danach zählt bei Spannen die Obergrenze. Was günstiger sein könnte, steht in `maybeCheaper`. Grundgebühr und Zeitgebühr fließen nicht in den Vergleich ein.
- **Tarife getrennt von Stationen:** `MyTariffs` ist wie `NearbyStations` eine gemeinsame Instanz für Handy und Auto, aber unabhängig davon. Ist die Tarifliste unbrauchbar, fehlen nur die Preise. Die Empfehlung kennt keine Preise.
- **Tarifauswahl:** gibt es nur am Handy, vorausgewählt ist nichts. Sie liegt in den Einstellungen der App und ist von Sicherung und Geräteübertragung ausgenommen.
- **Betreiberfilter:** Ohne Auswahl sind alle zu sehen, sonst nur die gewählten, in Liste, Karte, Empfehlung und Auto. Ändern lässt er sich nur am Handy, gespeichert wird er wie die Tarifauswahl. Verglichen wird der angezeigte Kurzname (`Operator.shortName`) ohne Groß- und Kleinschreibung. Führen Quellen denselben Betreiber unter verschiedenen Namen, stehen beide zur Wahl.
- **Bevorzugte Betreiber:** Empfohlen wird die nächste freie Station eines bevorzugten Betreibers, wenn sie höchstens 5 km weiter entfernt ist als die nächste freie überhaupt (`Recommendation.MAX_DETOUR`, Luftlinie, genau 5 km zählt noch), sonst die nächste freie. Die übrige Reihenfolge bleibt nach Entfernung. Im Auto gilt dieselbe Regel, für die erste Zeile aber nur unter den Stationen, die noch vor dir liegen (`NearbyOverview.recommendationAmong`). So kennt `PinnedOrder` nur die Fahrtrichtung, die Vorliebe bleibt in `domain`. Gewählt, verglichen und gespeichert wird wie beim Betreiberfilter.
- **Einstellungsmenü:** Der feste Ort am Handy für Tarife und bevorzugte Betreiber, erreichbar über den Knopf oben in Liste und Karte. Der Betreiberfilter bleibt als schneller Filter über der Liste. „Tarife wählen, um Preise zu sehen" steht in Liste und Details nur, solange kein Tarif gewählt ist. Die Leistungsstufe wird nicht gespeichert. Alle Seiten am Handy außer Liste und Karte liegen auf einem gemeinsamen Weg (`PageTrail`), „Zurück" führt immer zur vorigen.
- **Verschiedene Ladepunkte:** Ergeben die passenden Ladepunkte einer Station nicht denselben Vergleich, steht in der Liste „Preis je nach Ladepunkt" und in den Details der Preis an jedem Punkt. Im Auto gilt das, solange alle Punkte einzeln Platz haben.
- **Preis in der Liste im Auto:** Er steht in der zweiten Textzeile, nie im Titel. Gekürzt wird immer hinten, deshalb steht alles Einschränkende vor der Zahl: „bis 0,89 €" bei einer Spanne, „evtl." bei „falls Partner" oder „evtl. veraltet", der Grund folgt dahinter. Ein sicherer Preis steht vor der Leistung und übersteht so das Kürzen. Trägt die Zeile eine Belegungsdauer oder den Status, kommt der Preis zuletzt.
- **Preis im Detail im Auto:** Er bekommt eine eigene Zeile, solange dafür kein Ladepunkt weichen muss, sonst steht er unter jedem Punkt.
- **Geld** steht in ganzen Cent und brutto (`Money`). Ein fehlender Preis ist `null`, nie 0.
- **Karte zeigt die Liste:** Beide Karten bekommen einen `MapContent` aus derselben Lage wie die Liste und holen selbst keine Stationen. Im Auto tragen Zeile und Markierung dieselbe Nummer. Der eigene Standort ist der, auf den sich die Entfernungen beziehen, er springt also mit jedem Abruf weiter.
- **Farben am Handy:** `Theme.kt` setzt jede Farbrolle selbst, `ThemeTest` prüft die Kontraste. Dynamische Farben nutzen wir bewusst nicht, damit Frei und Belegt überall gleich aussehen. Das Startfenster (`themes.xml`) hat denselben Grund.
- **Vorlesen (TalkBack):** Jede Seite hat eine ausgezeichnete Überschrift (`Title`). Markierungen auf der Karte sind gezeichnet und nicht vorlesbar, deshalb öffnen Aktionen der Karte die wichtigsten Stationen.
- **Liste und Karte nebeneinander:** Ab 600 dp Breite zeigt das Handy beide (`NearbyPage`), sonst wird umgeschaltet. Andere Seiten bleiben höchstens 640 dp breit.
- **Lange Stationsnamen im Auto:** Jeder Titel geht in mehreren Längen an Android Auto (`Wording.titles`), das die längste passende nimmt. Alle hängen nur von der Station ab.
- **Größe der Markierungen:** Mit Nummer, also im Auto, 48 dp mit 24 dp Schrift, sonst 32 dp.
- **Status hat eine Form:** frei = voller Kreis, belegt = Quadrat, außer Betrieb = Raute, unbekannt = hohler, gestrichelter Kreis (`MarkerStatus`). Farbe kommt nur dazu.
- **Ausschnitt der Karte:** Von selbst zeigt sie dich oder den Suchort, die Empfehlung und insgesamt höchstens fünf Stationen (`focusOn`). Mehr lägen in dichten Gegenden übereinander. Geladen wird die Karte erst, wenn dieser Ausschnitt feststeht, bis dahin steht ein leerer Grund.
- **Eine Station auf der Karte zeigen:** Die Station steht in der Mitte und trägt einen gelben Hof, unabhängig von Status und Empfehlung (`highlighting`).
- **Station auf der Karte am Handy:** aus den Details über „Auf der Karte zeigen" (`StationOnMapPage`). Filter und „Hier suchen" fehlen dort, und der Ausschnitt gehört nur zu dieser Ansicht: Die Karte aller Stationen bleibt, wie du sie verlassen hast. Fällt die Station aus den Daten, bleibt sie dort und in den Details mit unbekanntem Status stehen (`rememberStation`). „Zurück" geht den Weg über Details und Karten Schritt für Schritt rückwärts (`PageTrail`), die Liste steht danach an der alten Stelle.
- **Station auf der Karte im Auto:** Ab Car-API 7 stehen die Details neben unserer Karte, die Station ist dort sofort hervorgehoben. Eine eigene Schaltfläche mit eigenem Bildschirm wäre ein Schritt mehr, und nach Meldung, Liste, zwei Umsortierungen und Details ist keiner übrig. Neben der Karte ist wenig Platz: Dauer der Ladesau, Vorbehalt und Preis stehen deshalb vorn im Text (`StationScreen.rows`). Mit Googles Listenkarte bleiben die Details ohne Karte.
- **Karte im Auto ab Car-API 7:** `MapWithContentTemplate` mit unserer Karte neben der Liste. Ältere Versionen zeigen Googles Listenkarte (`PlaceListMapTemplate`) mit denselben Zeilen.
- **Karte ohne Netz:** Lädt der Kartenstil nicht binnen fünf Sekunden, stehen die Markierungen auf leerem Grund. Der nächste neue Datenstand löst einen neuen Versuch aus.
- **Sprache:** Code auf Englisch, Kommentare, Tests und Oberfläche auf Deutsch.

## 4. Bauen und testen

Nötig sind ein JDK ab 17 und das Android-SDK mit Plattform 37.2. Den SDK-Pfad erwartet Gradle in `local.properties` (`sdk.dir=…`) oder `ANDROID_HOME`.

Alle Tests:

```bash
./gradlew test
```

App bauen, Ergebnis unter `app/build/outputs/apk/debug/`:

```bash
./gradlew :app:assembleDebug
```

### Im Auto-Simulator ansehen

Voraussetzung am Handy: USB-Debugging sowie in den Entwicklereinstellungen von Android Auto „Unbekannte Quellen" und „Infotainmentsystem-Server starten".

```bash
adb forward tcp:5277 tcp:5277
```

```bash
cd ~/Library/Android/sdk/extras/google/auto && ./desktop-head-unit -c config/default_720p.ini
```
