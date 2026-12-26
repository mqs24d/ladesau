# Ladesau: Begriffe und Bausteine

Dieses Dokument sagt, was unsere Wörter bedeuten und welcher Baustein was darf. Ziele und Phasen stehen in [PLAN.md](PLAN.md).

## 1. Begriffe

Jeder Begriff hat genau eine Bedeutung und genau einen Namen im Code.

### Drei Ebenen, die wir nie vermischen

| Ebene | Frage | Beispiel | Im Code |
|---|---|---|---|
| **Meldung** | Was sagt die Quelle? | „CHARGING seit 11:38 Uhr" | `StatusReport` |
| **Einschätzung** | Was halten wir davon, jetzt? | „lädt seit 34 min" oder „unklar, weil seit 9 Stunden" | `PointAssessment`, `Availability` |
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
| Ladestation | `Station` | Ort, an dem **ein** Betreiber Ladepunkte anbietet. Einträge desselben Betreibers im Umkreis von 50 m gelten als eine Station. |
| Ladepunkt | `ChargePoint` | Lädt genau **ein** Auto zur selben Zeit, egal wie viele Stecker er hat. „Frei" wird immer in Ladepunkten gezählt. |
| Stecker | `Connector` | Anschluss mit Steckertyp und Höchstleistung. Manche Quellen melden keinen. |
| EVSE-Kennung | `EvseId` | Weltweit eindeutige Nummer eines Ladepunkts, unabhängig von der Schreibweise. |
| Betreiber | `Operator` | Ihm gehört die Säule, er meldet den Status. |

### Deine Sicht

| Begriff | Code | Bedeutung |
|---|---|---|
| Ladebedarf | `ChargingNeed` | Mindestleistung und Stecker deines Autos |
| passend | `ChargingNeed.isMetBy` | Leistung **und** Stecker stimmen am selben Anschluss |
| Station in der Nähe | `NearbyStation` | Station mit Entfernung und nur den passenden Ladepunkten |
| Lage im Umkreis | `NearbyOverview` | alle Stationen in der Nähe und höchstens eine Empfehlung |

### Wörter, die leicht verwechselt werden

- **Betreiber und Tarifanbieter:** Dem einen gehört die Säule, mit dem anderen hast du den Vertrag. EnBW ist beides, trotzdem bleiben es zwei Begriffe. Der Tarifanbieter kommt mit dem Tarifprofil als `TariffProvider`.
- **Unbekannt, unklar und außer Betrieb:** „Unbekannt" heißt, die Quelle meldet nichts. „Unklar" schließt auch unglaubwürdige Meldungen ein. „Außer Betrieb" ist eine echte Meldung. Nichts davon zählt als frei oder belegt.
- **Belegt und lädt:** Belegt ist der Oberbegriff für lädt, blockiert und reserviert.
- **Unsere Station und die „Location" von OCPDB:** Manche Quellen melden jeden Ladepunkt als eigene Location. Zusammengefügt wird in `StationAssembler`.

## 2. Bausteine

```
                    ┌───────── app ─────────┐          steckt alles zusammen
                    ▼           ▼           ▼
                ui-phone     ui-car    source-ocpdb    austauschbar
                    └─────┬─────┘           │
                          ▼                 │
                    presentation            │          gemeinsamer Zustand, Wortlaut
                          └───────┬─────────┘
                                  ▼
                               domain                  Begriffe, Regeln, Anschlüsse
```

| Baustein | Aufgabe | Kennt | Android? |
|---|---|---|---|
| `domain` | Begriffe (`model`), Regeln (`rules`), Anschlüsse nach außen (`port`) | nichts | nein |
| `source-ocpdb` | holt OCPDB-Daten und übersetzt sie in unsere Begriffe | `domain` | nein |
| `presentation` | hält die Lage aktuell, enthält alle gemeinsamen Formulierungen | `domain` | nein |
| `ui-phone` | Handy-Oberfläche mit Compose | `presentation` | ja |
| `ui-car` | Android-Auto-Oberfläche | `presentation` | ja |
| `app` | verbindet die Bausteine, liefert den Standort | alle | ja |

**Die Noppen** sind `StationSource` und `PositionSource`. Wer sie erfüllt, lässt sich einstecken. Getauscht wird nur in `LadesauApplication`.

### Regeln

1. Pfeile zeigen nur nach unten. Gradle erzwingt das: Was nicht als Abhängigkeit eingetragen ist, lässt sich nicht benutzen.
2. Bausteine auf gleicher Höhe kennen sich nicht. Handy und Auto teilen nur `presentation`.
3. OCPDB-Wörter wie `OUTOFORDER` kommen außerhalb von `source-ocpdb` nicht vor.
4. Oberflächen rechnen und urteilen nicht, sie zeigen nur an.
5. Ein neuer Baustein entsteht erst, wenn er gebraucht wird, nicht auf Vorrat.

### Wo Neues hingehört

| Vorhaben | Ort |
|---|---|
| Tarifprofil | Begriffe und Preisregel in `domain`, neuer Anschluss `TariffSource`, neuer Baustein `source-tariffs` |
| Warteprognose | Regel in `domain`, neuer Anschluss für die Statistikdatei, neuer Baustein `source-statistics` |
| Empfehlung „Warten" | weitere Art von `Recommendation` in `domain` |
| Weitere Datenquelle | neuer Baustein neben `source-ocpdb` |
| Eigene Karte | in `ui-phone` und `ui-car`; ein gemeinsamer Baustein erst bei echter Überschneidung |

## 3. Festlegungen

- **Eine gemeinsame Instanz** von `NearbyStations` für Handy und Auto: gleicher Stand, keine doppelten Abrufe. Abgerufen wird höchstens alle 45 Sekunden, außer du aktualisierst selbst.
- **Erst nah, dann weit:** Beim ersten Abruf kommt zuerst der Umkreis von 5 km, danach bis zu 20 km. So steht schnell etwas auf dem Autodisplay.
- **Laden und nachtragen:** OCPDB braucht für einen ganzen Umkreis Sekunden, für Änderungen Bruchteile. `source-ocpdb` lädt deshalb einmal vollständig und fragt danach nur Änderungen ab. Neu geladen wird nach einem Ortswechsel und spätestens nach 15 Minuten.
- **Dichte Gegenden:** Erst zählen, dann den Umkreis auf rund 250 Einträge verkleinern. Über 490 Einträgen begrenzt OCPDB die Abrufe. Gemeldet wird das tatsächlich abgedeckte Gebiet.
- **Haupt-Thread frei halten:** Lesen und Bewerten laufen im Hintergrund. Android Auto meldet sonst „App reagiert nicht".
- **Datenschutz:** Nur der auf rund 100 m gerundete Standort geht an OCPDB.
- **Ausfall:** Der letzte Stand bleibt sichtbar, nach fünf Minuten aber ohne Empfehlung.
- **Unplausible Belegung:** An Schnellladern gilt eine Belegung über vier Stunden als unklar. Der Wert ist gesetzt, nicht gemessen.
- **Reihenfolge im Auto:** Im Stand ändern automatische Updates nur Texte. Neu sortiert wird nach 5 km Fahrt, wenn du an der ersten Station vorbei bist, wenn eine wegfällt oder noch Platz ist (`PinnedOrder`).
- **Vorbei** heißt: Die Station ist über 1 km weg und du entfernst dich von ihr (`DrivenTrack`). Sie rückt ans Ende und wird im Auto nicht mehr empfohlen.
- **Schrittgrenze:** Android Auto erlaubt fünf Schritte. Meldet es freie Aktualisierungen (`isAppDrivenRefreshEnabled`), zählt neu sortieren nicht dazu. Sonst sortiert die Liste höchstens zweimal von allein und bittet danach mit „Aktualisieren ↻" um einen Druck auf die Schaltfläche. Der zählt nie als Schritt.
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
