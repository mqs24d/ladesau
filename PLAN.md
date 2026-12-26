# Ladesau: Projektplan für die Lade-App mit Android Auto, Warteprognose und eigenen Tarifen

Aufgaben, Fehler und neue Ideen stehen in den [Issues](https://github.com/mqs24d/ladesau/issues). Dieses Dokument enthält Ziel, Datenlage, Entscheidungen und grobe Phasen, [ARCHITEKTUR.md](ARCHITEKTUR.md) die Begriffe und Bausteine.

Stand: 26.12.2026. „Gemessen" heißt: an diesem Tag selbst gegen die Live-Schnittstelle geprüft.

## 1. Kurzfassung

- **Machbar.** Der Belegungsstatus samt „belegt seit" ist für Deutschland offen und kostenlos abrufbar, auch für EWE Go.
- **Akkustand fremder Autos: nicht verfügbar.** Das amtliche Datenprofil hat dafür kein Feld. Ersatz ist eine Schätzung, wann ein Platz frei wird.
- **Entschieden: eigene App, kein EVMap-Fork.** Gründe in Abschnitt 10.
- **Eigener Mehrwert:** Das Autodisplay beantwortet zwei Fragen: „Lohnt sich das Warten?" und „Was kostet es mit meinem Tarif?".

Beispiel für das Ziel im Auto (Werte erfunden):

```
EWE Go Musterstraße · 2,1 km · 150 kW
0 von 4 frei · Chance auf freien Platz in 20 min: hoch
0,52 €/kWh mit EWE Go
  Punkt 1   lädt seit 34 min
  Punkt 2   lädt seit 28 min
  Punkt 3   lädt seit 6 min
  Punkt 4   defekt
Alternative: 3 von 6 frei, 4,8 km weiter
```

## 2. Welche Daten es gibt

| Information | Verfügbar? | Quelle / Bemerkung |
|---|---|---|
| Standort, Betreiber, Stecker, Leistung | ja | OCPDB, GoingElectric, Open Charge Map |
| Frei / lädt / blockiert / defekt | ja | OCPDB, je Ladepunkt |
| Belegt seit | ja | OCPDB, Feld `status_last_updated` |
| Preis ohne Vertrag, Blockiergebühr | teilweise | OCPDB, je Ladepunkt zugeordnet; Betreiber melden uneinheitlich |
| Preis mit eigenem Vertrag | nicht als offene Daten gefunden | eigene Tarifliste, siehe Abschnitt 5 |
| Aktuelle Ladeleistung | selten | Feld im Profil vorhanden, 4 von 40 Datenangeboten füllen es |
| Restladezeit | sehr selten | Feld vorhanden, 2 von 40 Datenangeboten füllen es |
| Akkustand des ladenden Autos | **nein** | kein Feld im AFIR-Profil; die Säule kennt ihn meist nur bei DC |
| Geladene kWh der laufenden Sitzung | **nein** | kein Feld im AFIR-Profil |
| Wartende Autos vor Ort | **nein** | in keiner geprüften Quelle |
| Akkustand des eigenen Autos | je nach Fahrzeug | Car App Library; EVMap nutzt es bereits |

### Hauptquelle: OCPDB von MobiData BW

Die [Open ChargePoint DataBase](https://api.mobidata-bw.de/ocpdb/documentation/public.json) bündelt die Pflichtdaten der Betreiber. Der Abruf lief ohne Schlüssel und Anmeldung.

Gemessen:

- rund 149.000 Ladepunkte mit gemeldetem Status (inklusive „unbekannt"), davon 16.845 gerade ladend; Dubletten sind möglich
- EWE Go: 3.232 Ladepunkte, eigener Live-Feed, letzte Aktualisierung unter einer Minute alt
- 30 km um Oldenburg: 36 ladende EWE-Punkte, mittlere bisherige Belegung 22 Minuten
- Umkreisabfrage mit 10 km Radius: 0,8 bis 1,9 Sekunden bei Oldenburg, aber 4 bis 14 Sekunden im dichten Raum Stuttgart. Nur Änderungen abzufragen dauert dort 0,1 bis 0,6 Sekunden, so macht es die App.
- „Belegt seit" bleibt stabil: Bei allen 28 EWE-Punkten, die 26 Minuten lang durchgehend luden, blieb der Zeitstempel gleich. Bei EnBW galt das für 6 von 7; der siebte kann auch neu belegt worden sein.

Schwächen:

- **EnBW** hinkte rund 10 Minuten hinterher.
- **Eco-Movement** (Sammelanbieter) meldet teils tagelange Belegungen. Ob das Dauerparker oder hängende Meldungen sind, geht aus den Daten nicht hervor.
- **Tesla** meldete in einem [Praxistest](https://github.com/FelixSchramm/charging-infrastructure-in-germany/blob/HEAD/etl/afir/docs/afir-testbericht-2026-11-30.md) 78 % der Punkte als „unbekannt".
- **Abruflimit:** Abfragen mit 500 oder mehr Einträgen oder mit Blättern (`offset`) sind je Nutzer begrenzt. Kleinere Umkreisabfragen liefen im Test ohne Einschränkung. Die App bleibt deshalb unter 500 Einträgen.
- **Nutzungsbedingungen:** Für diese API habe ich keine konkreten Regeln gefunden. Vor einer Veröffentlichung beim Betreiber nachfragen. Einige Quellen verlangen Namensnennung (CC BY).

### Stehengebliebene Quellen (26.12.2026)

OCPDB führt eine Quelle auch dann als `ACTIVE`, wenn sie seit Stunden nichts Neues hat. Der Endpunkt `sources` nennt aber `realtime_data_updated_at`. Laut [Quelltext](https://github.com/binary-butterfly/ocpdb/blob/HEAD/docs/import_datex.md) ist das bei den DATEX-Quellen die Veröffentlichung der letzten Lieferung, bei einigen anderen der letzte Abruf. Es ist nie die letzte Statusänderung, bleibt aber stehen, wenn eine Quelle nur Änderungen liefert und sich nichts ändert.

| Quelle | Einträge | Rückstand gegen 17:25 Uhr UTC | Jüngste Statusänderung | Deutung |
|---|---|---|---|---|
| EnBW | 2.484 | 5 Std. 17 min | passt zum Stand | hängt hinterher; der Stand bewegte sich langsam und sprang auch zurück |
| Tesla | 335 | 3 Std. 5 min | passt zum Stand | hängt hinterher, der Stand bewegte sich langsam |
| Inergia | 3 | 4 Std. 40 min | am Vortag | wahrscheinlich nur ruhig: fünf Ladepunkte, alle frei |
| Neckarbogen | 24 | unter 1 min | 7 Std. vorher | ruhig, Stand trotzdem frisch, weil OCPDB hier den Abruf einträgt |
| übrige | 9 bis 19.877 | höchstens 2 min | wenige Minuten | liefert |

Eine feste Grenze von 15 Minuten hätte Inergia fälschlich aussortiert. Deshalb hängt sie von der Größe der Quelle ab. Für große Quellen reichen 15 Minuten: EnBW lag früher auch im Normalbetrieb rund 10 Minuten zurück. Nicht gemessen ist, wie lange mittelgroße Quellen nachts schweigen.

### Geprüft: zwei Schnittstellen von bund.dev (26.12.2026)

| Schnittstelle | Ergebnis | Rolle in der App |
|---|---|---|
| [Ladesäulenregister](https://ladestationen.api.bund.dev) (Bundesnetzagentur) | Die dokumentierte Adresse verlangt ein Zugangstoken („Token Required"). Laut Beschreibung ein Verzeichnis der Ladesäulen, kein Live-Status. | Nicht direkt nötig: OCPDB enthält die Registerdaten als Quelle `bnetza_api`, Stand dort 21.12.2026. |
| [Autobahn-API](https://autobahn.api.bund.dev) (Autobahn GmbH) | Läuft ohne Schlüssel, 0,15 bis 0,25 Sekunden. Ladestationen mit Ort, Leistung, Betreiber und Ausstattung, aber ohne Belegung und Preis. | Idee für später, siehe unten. |

Stichprobe mit allen 38 Autobahn-Ladestationen an A1 und A29: Alle 38 haben in OCPDB einen Eintrag im Umkreis von 250 m, 26 davon mit einer Live-Quelle. Bei 12 gibt es nur Registerdaten, dort zeigt die App „Status unbekannt". Verglichen wurde nur die Lage, nicht jede Station einzeln.

Möglicher Nutzen der Autobahn-API:

- Staus, Unfälle, Baustellen und Sperrungen in der Nähe einer Station anzeigen
- Ausstattung an der Autobahn, etwa Überdachung, Beleuchtung oder Toilette
- Daten kommen je Autobahn, nicht je Umkreis; die App muss sie selbst nach Entfernung filtern

### Ladesäulenregister als Ergänzung (26.12.2026)

Manche Betreiber, etwa die Pfalzwerke, kennt OCPDB nur aus dem Register. Die App ergänzt diese Stationen mit „Status unbekannt". Damit keine Säule doppelt erscheint, wurden Register und Live-Daten in sechs Stadtgebieten verglichen (je 5 km Umkreis: Mannheim, Stuttgart, Karlsruhe, Landau, Oldenburg, Kaiserslautern; ausgewertet wurden 635 Registereinträge abseits des Rands).

- **Gleiche EVSE-Kennung in beiden Quellen:** 92 Einträge. Davon lagen 82 höchstens 25 m auseinander, 88 höchstens 50 m, einer 189 m.
- **Die Kennung allein reicht nicht:** Viele Registereinträge tragen eine Ersatzkennung (`BNETZA…`), und Betreiber heißen anders, zum Beispiel „ESEL.CAB GmbH" im Register und „ChargePoint" live.
- **Bei Schnellladern ohne gleiche Kennung** waren Nachbarn derselben Leistungsklasse bis 50 m durchweg dieselbe Säule. Zwischen 55 und 100 m waren es fast nur fremde, etwa Pfalzwerke neben Lidl. Daher die Grenze von 50 m.
- **Ausnahmen mit gleicher Adresse** (Aral, Vattenfall) lagen 54 bis 220 m auseinander. Daher bei gleicher Adresse 250 m.
- **Leistungsklasse:** Neben langsamen Live-Säulen stehen oft Schnelllader eines anderen Betreibers. Ohne diese Prüfung wären sie verschwunden.

Grenze: Bei langsamen Säulen in Innenstädten kann die 50-m-Regel vereinzelt eine echte Nachbarstation verdecken.

### Live-Daten der Pfalzwerke (26.12.2026)

**Ergebnis:** Die Daten gibt es offen, sie stecken in der Quelle eRound. OCPDB bindet eRound noch nicht ein, laut MobiData BW ist das für [Anfang 2027 geplant](https://github.com/mobidata-bw/ocpdb/issues/1). **Empfehlung: darauf warten und nichts Eigenes anbinden.** Danach bekommen die Stationen voraussichtlich ohne Änderung an der App einen Live-Status.

- **Ursache:** Die Pfalzwerke kündigten für Anfang 2025 den [Wechsel zu eRound](https://www.electrive.net/2024/12/10/pfalzwerke-migrieren-auf-it-backend-eround/) an, einem System der Hamburger Energienetze. In OCPDB stehen sie bisher nur über das Ladesäulenregister. Auch unter ihrer Kennung `DE*PWA` fand sich in fünf Gebieten der Pfalz keine Live-Station.
- **Angebot:** Auf der Mobilithek gibt es [Status](https://mobilithek.info/offers/961629419076456448) und [Stammdaten](https://mobilithek.info/offers/961625658278940672) von eRound, Lizenz CC0. Die OCPDB-Software enthält das Einlesen schon (`datex2_eround`), MobiData BW hat es nur noch nicht eingeschaltet.
- **Stichprobe:** Die Stammdaten enthalten 18.550 Ladepunkte, davon 2.475 der Pfalzwerke an 520 Standorten. In rund einer Minute kamen 56 Statusmeldungen, 6 davon von den Pfalzwerken, die jüngste wenige Sekunden alt. Wie vollständig und verlässlich der Status über den Tag ist, zeigt das nicht.

| Weg | Zugang und Kosten | Abdeckung | Bewertung |
|---|---|---|---|
| eRound über OCPDB | keiner, kostenlos | alle 18.550 Ladepunkte | **empfohlen**, geplant für Anfang 2027 |
| eRound direkt von der Mobilithek | Einzelabruf ohne Anmeldung erlaubt; laufend nur mit Abo und Maschinenzertifikat, Kosten und Zugang für Privatpersonen ungeklärt | gleich | braucht einen eigenen Server: Der Abruf liefert nur die letzten Änderungen, die Stammdaten sind 118 MB groß. Rückfallweg |
| Roaming-Plattformen, etwa Hubject | in der Regel nur mit Vertrag | nicht geprüft | für ein privates Projekt unpassend |

**Woher EWE Go den Status hat,** ist nicht belegt; Roaming ist wahrscheinlich. Für uns ist es unerheblich, weil dieselben Daten offen vorliegen.

**Weitere Betreiber ohne Live-Daten in OCPDB** (Registereinträge, gesucht nur unter dem genauen Betreibernamen): Aldi Süd 808, E.ON Drive 585, Comfortcharge 221. Comfortcharge kommt mit eRound. E.ON Drive liefert über Ampeco, dessen Stammdaten verstoßen laut [OCPDB](https://github.com/binary-butterfly/ocpdb#data-sources) gegen das Schema. Für Aldi Süd ist keine Quelle bekannt.

**Prüfen, sobald `datex2_eround` in OCPDB auftaucht:**
- Erscheinen die Stationen live, und verschwindet der passende Registereintrag?
- Gibt es doppelte Stationen? EWE Go ist auch bei eRound Dateneigner, teils unter anderen Kennungen (`DE*2GO` statt `DE*EWE`).
- Stimmen die Leistungsangaben? Eine [andere Auswertung](https://github.com/felixschirrmann/mobilithek/blob/HEAD/db/SCHEMA.md) fand bei der Gesamtleistung je Säule Einheitenfehler.

### Weitere Quellen

| Quelle | Rolle |
|---|---|
| [Mobilithek](https://mobilithek.info) | Amtliche Ursprungsquelle. Braucht Registrierung, Maschinenzertifikat und ein Abo je Betreiber. Rückfallweg, falls OCPDB ausfällt. |
| Interne API der EnBW-Website | Nutzt EVMap heute, mit einem fest eingebauten Schlüssel. Kann jederzeit wegfallen, daher nicht darauf aufbauen. |
| Interne API von EWE Go | Nicht nötig, die Daten kommen über OCPDB. |

## 3. Vergleichbare Apps

| App | Live-Status im Auto | „Belegt seit" | Warteprognose |
|---|---|---|---|
| [EVMap](https://github.com/ev-map/EVMap) | ja | nur am Handy, **nicht im Auto** (im Code geprüft) | nein; Preise nur per Link zu Chargeprice |
| [Chargeprice](https://www.chargeprice.net/de/mobile-apps/) | ja, im Abo | widersprüchliche Angaben | nicht gefunden |
| [Google Maps](https://thedriven.io/2025/11/21/google-maps-now-predicts-ev-charger-availability-just-in-time-for-christmas/) | ja | nicht gefunden | ja, Prognose zur Ankunft |
| [ChargeIndex](https://www.schmidtisblog.de/chargeindex-carplay-android-auto-ladepreise-1823798/) | ja, kostenlos | nicht gefunden | nicht gefunden |
| EWE Go | laut dir kein Android Auto | laut dir ja | nicht gefunden |

Die Lücke ist also: **Belegungsdauer je Ladepunkt, Warteprognose und eigener Preis zusammen auf dem Autodisplay.**

## 4. Warteprognose

**Frage:** Wie wahrscheinlich wird in den nächsten 20 Minuten mindestens ein passender Platz frei?

1. Die App kennt die Zahl der Ladepunkte und weiß, seit wann die Station voll ist.
2. Eine Tabelle aus dem Archiv sagt, wie oft in vergleichbaren Lagen innerhalb von 20 Minuten etwas frei wurde.
3. „Belegt seit" je Ladepunkt zeigt die App zusätzlich an, es fließt vorerst nicht in die Chance ein.
4. Die App zeigt „hoch", „mittel" oder „gering", keine Scheingenauigkeit.

**Regeln:**

- Meldet der Betreiber eine echte Restzeit, hat sie Vorrang.
- Belegungen, die unplausibel lang sind (am Schnelllader über 24 Stunden), gelten als „Status unsicher" und zählen nicht mit.
- AC-Punkte (bis 22 kW) bekommen nur „belegt seit". Dort wird oft über Nacht geparkt.
- Ein kurzer Wechsel unter 2 Minuten gilt nicht als neuer Ladevorgang.
- Hinweis in der App: Wartende Autos sind in den Daten nicht sichtbar.

### Historie: öffentliches Archiv von MobiData BW

[MobiData BW archiviert den Stationsstatus](https://mobidata-bw.de/dataset/e-ladesaulen/resource/89fb3a0b-cc42-48a6-b17a-8f1b46abccf1) seit dem 28.01.2026. Lizenz: Datenlizenz Deutschland Namensnennung 2.0.

- **Inhalt:** je Station die Zahl freier, ladender und gestörter Punkte. Gespeichert wird alle zehn Minuten bei Änderungen, sonst stündlich.
- **Abruf:** gefilterte Abfrage über eine Schnittstelle (im Test die letzten 7 Tage) oder Tagesdateien (geprüft: 81 bis 195 MB als CSV, eine Parquet-Datei mit 17 MB).
- **Lücke:** 2. bis 14.12.2026. EWE Go ist erst seit dem 01.12.2026 enthalten. EnBW reicht mindestens bis 12.10.2026 zurück (älteste geprüfte Datei), vergleichbar sind die Daten aber erst ab etwa 19.11.
- **Grenze:** keine einzelnen Ladepunkte und keine einzelnen Ladevorgänge.

Das passt trotzdem zur Frage der App. Statt Ladedauern zu schätzen, lässt sich direkt zählen: Wie oft wurde an einer vollen Station innerhalb von 20 Minuten etwas frei?

### Rückblick-Test (26.12.2026)

Grundlage: 61 Archivtage, rund 2.700 Schnellladestationen (ab 50 kW) von EnBW und EWE Go in ganz Deutschland. Gelernt wurde auf früheren Tagen, geprüft auf späteren.

**Beste Lösung war eine einfache Tabelle** aus Zahl der Ladepunkte und Dauer, seit der die Station voll ist, getrennt nach Betreiber. Ein aufwendigeres Modell mit Uhrzeit, Wochentag und Stationsverlauf sagte zu optimistisch voraus und war bei EnBW nicht genauer. Bei EWE Go trennte es etwas besser; mit mehr Daten lohnt ein neuer Vergleich.

Vorhersage „wird in 20 Minuten etwas frei?" auf ungesehenen Tagen:

| Test | Stufe | Anteil der Fälle | vorhergesagt | eingetroffen |
|---|---|---|---|---|
| EnBW, 14. bis 18.12. | gering (unter 30 %) | 20 % | 27 % | 30 % |
| | mittel | 45 % | 45 % | 43 % |
| | hoch (ab 60 %) | 35 % | 67 % | 67 % |
| EWE Go, 19. bis 25.12. | mittel | 40 % | 56 % | 58 % |
| | hoch (ab 60 %) | 60 % | 66 % | 71 % |

Gemessene Häufigkeit „frei in 20 Minuten":

| Station | gerade voll geworden | seit 30 bis 59 min voll | seit 60 min oder länger voll |
|---|---|---|---|
| EnBW, bis 2 Punkte | 43 % | 39 % | 26 % |
| EnBW, 3 bis 4 Punkte | 65 % | 57 % | 34 % |
| EnBW, ab 8 Punkten | 78 % | 67 % | 44 % |
| EWE Go, bis 2 Punkte | 60 % | 68 % | 35 % |
| EWE Go, 3 bis 4 Punkte | 76 % | 70 % | 14 % |

**Folgen für die App**

- **20 statt 10 Minuten anzeigen.** Für 10 Minuten kam keine Station verlässlich auf „hoch".
- **Viele Ladepunkte sind das beste Zeichen**, nicht eine lange Belegung.
- **Seit über einer Stunde voll heißt eher weiterfahren.** Ursache können Andrang, Dauerparker oder hängende Meldungen sein.
- „Hoch" bedeutet etwa zwei von drei Fällen, keine Zusage. Daneben immer eine Alternative zeigen.

**Grenzen**

- Die Stufen trennen mäßig, bei EWE Go schwach. Dort liegen nur 13 Archivtage vor, die Testwoche war die Weihnachtswoche. Mit mehr Daten neu prüfen.
- Raster von 10 Minuten: Kurz frei gewordene und gleich wieder belegte Plätze fehlen.
- Die Belegungsdauer einzelner Ladepunkte steht nicht im Archiv. Ob sie die Prognose verbessert, ist offen und wäre der Grund für einen eigenen Sammler.

## 5. Tarifprofil

Du wählst einmal deine Tarife, zum Beispiel „EWE Go" und „EnBW M". Die App zeigt danach je Station den günstigsten deiner Preise und mit welchem Tarif er gilt.

**So entsteht der Preis**

1. Der Betreiber steckt in der Kennung des Ladepunkts: `DE*EWE…` ist EWE Go, `DE*EBW…` ist EnBW.
2. Betreibt der Tarifanbieter die Säule selbst, gilt sein fester Preis.
3. An fremden Säulen gilt der Partnerpreis des Tarifs, falls er eindeutig ist, sonst eine Spanne.
4. Zum Vergleich steht der Preis ohne Vertrag daneben, falls der Betreiber ihn meldet. Netto gemeldete Preise rechnet die App in brutto um.

**Startdaten**

| Tarif | Eigene Säulen | Fremde Säulen | Grundgebühr | Stand |
|---|---|---|---|---|
| EWE Go | 0,52 €/kWh | 0,62 €/kWh; ab 4 Std. 0,10 €/min, höchstens 24 € | keine | [Anbieterseite](https://www.ewe-go.de/ladetarif), geprüft 26.12.2026 |
| EnBW S | 0,54 €/kWh | je nach Betreiber 0,54 bis 0,89 €/kWh | keine | [Anbieterseite](https://www.enbw.com/elektromobilitaet/produkte/ladetarife), geprüft 26.12.2026 |
| EnBW M | 0,44 €/kWh | wie EnBW S | 5,99 €/Monat | wie EnBW S |
| EnBW L | 0,37 €/kWh | wie EnBW S | 11,99 €/Monat | wie EnBW S |

EnBW berechnet in allen drei Tarifen an eigenen und fremden Säulen ab 4 Std. 0,10 €/min, höchstens 12 €. Die Preise stehen auf der Seite nur in Bildern. Für fremde Säulen nennt dieselbe Seite an anderen Stellen auch 0,56 und 0,59 € als Untergrenze; übernommen ist die Angabe aus der Preistabelle.

**Wie gut die Kennung den Betreiber verrät (26.12.2026)**

- Live-Daten: In je 450 Stationen trugen alle 1.440 Ladepunkte von EWE Go `DEEWE` und alle 1.671 von EnBW `DEEBW`.
- Register: In Oldenburg (12 km) und Stuttgart (5 km) hatten 622 von rund 1.080 Ladepunkten nur eine Ersatzkennung (`BNETZA…`). Dort bleibt der Preis unbekannt, ebenso bei den wenigen Kennungen in anderer Form.

**Regeln**

- Die Tarifliste ist eine kleine Datei, getrennt von der App. Preisänderungen brauchen so kein App-Update.
- Jeder Preis trägt ein Prüfdatum. Ist es älter als 60 Tage, zeigt die App „Preis evtl. veraltet".
- Du kannst jeden Preis überschreiben und eigene Tarife anlegen.
- Ist ein Partnerpreis unklar, steht dort eine Spanne oder „Preis unbekannt", nie ein geratener Wert.
- Ob ein Tarif an einer fremden Säule überhaupt gilt, melden die offenen Daten nicht. Die App schreibt deshalb „falls Partner".
- Grundgebühren fließen nicht in den kWh-Preis ein, sind aber beim Tarif sichtbar.
- Deine Tarifauswahl bleibt auf dem Handy.

## 6. Funktionen

**Version 1 (Kern)**
- Liste und Karte der Ladestationen im Umkreis, am Handy und im Auto
- Status und „belegt seit" je Ladepunkt, mit Alter der Daten
- Tarifprofil mit EWE Go und EnBW, Preis direkt in Liste und Details
- Empfehlung „Hinfahren", wenn irgendwo ein passender Platz frei ist (braucht keine Prognose)
- Filter: Mindestleistung, Stecker, Betreiber
- Navigation an Google Maps übergeben

**Version 2 (Warten oder weiterfahren)**
- Empfehlung „Warten lohnt sich wohl", mit Chance auf einen freien Platz in 20 Minuten
- Beobachten: Meldung, sobald an der gewählten Station etwas frei wird
- Favoriten
- Weitere Tarife
- „🐷 Ladesau" für auffällig lange Belegungen an Schnellladern (gebaut, [Issue 4](https://github.com/mqs24d/ladesau/issues/4))

**Ideen für später**
- Prognose für den Ankunftszeitpunkt statt für jetzt
- Kosten eines Ladestopps, etwa von 20 auf 80 % für dein Auto
- Hinweis auf Blockiergebühren, beim eigenen Laden und als Anzeichen, dass ein Platz bald frei wird
- „Wahrscheinlich fertig, steht noch": Punkt meldet `BLOCKED` nach `CHARGING`
- Typische Auslastung nach Wochentag und Uhrzeit, Zuverlässigkeit einer Station
- Eigener Akkustand: nur erreichbare Stationen zeigen
- Stau, Baustelle oder Sperrung nahe einer Autobahn-Station anzeigen (Autobahn-API)
- „Hier warten 2 Autos" als Meldung von Nutzern
- Widget und Android Automotive

### Startbildschirm im Auto (entschieden am 26.12.2026)

Links die Liste, rechts die Karte. Die beste Empfehlung steht als erste, hervorgehobene Zeile oben. Entwürfe: [Mockups](https://claude.ai/artifact/WUVU4C3X2aJh6KuVMrHMUP). Sie zeigen Preise mit EWE Go und EnBW M als Beispiel.

- Ist irgendwo ein passender Platz frei, lautet die Empfehlung „Hinfahren".
- Ist alles belegt, steht dort die Station mit der besten Chance: „Warten lohnt sich wohl".
- Ist alles belegt und keine Chance hoch genug oder fehlt die Prognose, entfällt die Zeile und die normale Liste bleibt.
- Der Preis steht in der zweiten Textzeile neben Entfernung und Leistung. Er entscheidet nur zwischen ähnlich guten Stationen, sonst schickt die App dich für wenige Cent weit weg.
- Die Empfehlung darf nicht ständig wechseln: Neue Zeilentitel können bei Android Auto als neuer Schritt zählen.

## 7. Technik

```
OCPDB ──Umkreisabfrage──────────────▶ App (Handy + Android Auto)
  └────Statuswechsel──▶ Archiv/Sammler ──▶ Statistik ──▶ App
Tarifliste (gepflegte Datei) ───────────────────────────▶ App
```

| Teil | Wahl | Grund |
|---|---|---|
| Sprache | Kotlin | Standard für Android und Android Auto |
| Handy-Oberfläche | Jetpack Compose, Material 3 | eigene Gestaltung ohne Altlasten |
| Auto-Oberfläche | Car App Library, Kategorie POI | einziger Weg für Karte und Liste in dieser Art App |
| Karte | MapLibre mit OpenStreetMap-Daten | keine Google-Kartenkosten; Kacheln und Stile von OpenFreeMap, siehe unten |
| Lokaler Speicher | Tarifauswahl in den App-Einstellungen, später Room | Room erst für Favoriten und letzten Stand |

**Aufbau in Bausteinen:** Begriffe, Module und ihre Regeln stehen in [ARCHITEKTUR.md](ARCHITEKTUR.md). Kern: Fachlogik ohne Android, Datenquelle austauschbar, Handy und Auto auf derselben Logik.

**Weitere Festlegungen**

- Version 1 braucht keinen eigenen Server. Die Tarifliste liegt als Datei an einer festen Adresse, eine Kopie steckt in der App.
- Ein eigener Sammler wäre ein kleiner Dienst mit Datenbank. Er liefert der App nur eine kompakte Statistikdatei und hält das Abruflimit ein.
- Dieselbe Säule kann aus mehreren Quellen kommen. Zusammengeführt wird über die Kennung des Ladepunkts.
- Der Sammler speichert Ladepunkte, keine Personen. Der Standort geht nur gerundet an OCPDB.
- EVMap-Bausteine dürfen mit Lizenzhinweis übernommen werden (MIT), etwa für das Zeichnen der Karte im Auto.

### Kartenanbieter: OpenFreeMap (gewählt am 26.12.2026)

Gesucht war ein Anbieter mit OpenStreetMap-Daten, ohne Konto und Schlüssel, mit hellem und dunklem Stil für MapLibre.

| Anbieter | Konto | Bedingungen (gelesen am 26.12.2026) | Ergebnis |
|---|---|---|---|
| [OpenFreeMap](https://openfreemap.org) | nein | Apps und gewerbliche Nutzung erlaubt, keine Grenze für Abrufe; fertige helle und dunkle Stile | **gewählt** |
| [VersaTiles](https://versatiles.org/terms/) | nein | erlaubt, aber privat in der Freizeit betrieben, mit Abrufgrenzen und Änderungen ohne Ankündigung; bittet Apps, sich zu melden | Ausweichlösung |
| [OpenStreetMap selbst](https://operations.osmfoundation.org/policies/vector/) | nein | kleine, spendenfinanzierte Server, Sperre ohne Vorwarnung möglich | nicht für Apps gedacht, die wachsen sollen |

- **Stile:** „positron" hell, „fiord" dunkel. Im Stil „dark" waren Straßen kaum zu erkennen. Ortsnamen stellt die App auf Deutsch um, die Stile bevorzugen englische.
- **Grenzen:** keine Zusage zur Verfügbarkeit, der Dienst kann jederzeit enden. Vorausladen für unterwegs nur bis 3.000 Kacheln und 50 MB je Download; die App lädt nichts voraus, MapLibre behält nur Gesehenes im Zwischenspeicher.
- **[Bedingungen](https://openfreemap.org/tos/):** Sie gelten durch die Nutzung, ohne Anmeldung. Wer den Dienst in eine App einbaut, muss mindestens 18 sein. Vor einer Veröffentlichung selbst lesen.
- **Was der Anbieter erfährt:** IP-Adresse, Kennung der App (`de.ladesau.app` mit Version) und die geladenen Kacheln, also ungefähr die gezeigte Gegend. Den Standort selbst sendet die App nicht, die Karte öffnet aber rund um ihn. Laut [Datenschutzerklärung](https://openfreemap.org/privacy/) stehen in den Zugriffsprotokollen weder IP-Adresse noch Kachel, Fehlerprotokolle können beides enthalten; gelöscht wird nach 7 Tagen. Ausgeliefert wird über Cloudflare.
- **Pflichtangabe:** „© OpenStreetMap" und „© OpenMapTiles" stehen fest auf beiden Karten.

### Auswertung statt eigener Sammler (Empfehlung, noch nicht entschieden)

Mit dem Archiv (Abschnitt 4) ist zum Start kein dauernd laufender Sammler nötig. Ein Skript holt einmal pro Woche die neuen Archivdaten und erzeugt die Statistikdatei für die App. Es läuft auf dem Mac, dem Pi oder als kostenloser Zeitplan bei GitHub, weil es auf die Minute nicht ankommt.

Ein eigener Sammler lohnt sich erst, wenn die Prognose einzelne Ladepunkte oder ein feineres Raster braucht oder das Archiv ausfällt. Dafür gilt der folgende Abschnitt.

### Wo ein eigener Sammler laufen würde (Empfehlung, noch nicht entschieden)

**Empfehlung: der vorhandene Raspberry Pi 3.** Die Aufgabe ist klein. Gemessen für 30 km um Oldenburg:

- 1.010 Ladepunkte mit Status, davon 420 ab 50 kW
- vollständiger Stand: rund 90 KB komprimiert, etwa 1 Sekunde
- nur Änderungen der letzten 3 Minuten: rund 3 KB, 0,3 Sekunden

Bei einer Abfrage pro Minute und einem vollständigen Abgleich pro Stunde sind das hochgerechnet unter 10 MB am Tag.

| Möglichkeit | Eignung | Kosten (geschätzt) |
|---|---|---|
| **Raspberry Pi 3** | gut; aktuelles [Raspberry Pi OS](https://www.raspberrypi.com/software/operating-systems/) (64 Bit, Lite) unterstützt ihn | etwa 10 € Strom im Jahr |
| FRITZ!Box 7490 | nicht als Rechner: eigene Programme bräuchten inoffizielle Firmware, und die [Update-Zusage endete im Oktober 2025](https://www.t-online.de/digital/aktuelles/id_101572358/13-jahre-alter-router-fritzbox-erhaelt-update-trotz-support-ende.html) | keine |
| Kleiner Mietserver | sehr gut, weniger Ausfälle; sinnvoll bei Veröffentlichung oder ganz Deutschland | wenige Euro im Monat |
| Kostenlose Zeitpläne, etwa GitHub Actions | ungeeignet, nicht minutengenau | keine |

**Aufbau auf dem Pi**

- Per Netzwerkkabel an den Router, Sammler startet nach Stromausfall von selbst.
- Datenbank auf einem USB-Speicher statt auf der SD-Karte, geschrieben wird gebündelt. SD-Karten verschleißen sonst zuerst.
- Tägliche Sicherungskopie. Dafür taugt auch ein USB-Speicher an der FRITZ!Box.
- **Kein Zugriff von außen nötig:** Der Pi lädt einmal täglich die kleine Statistikdatei zu einem Webspeicher hoch, und die App holt sie dort. Am Router muss kein Port geöffnet werden.
- Ausfälle werden als Lücke markiert, damit sie die Statistik nicht verfälschen. Die App läuft weiter, weil sie den Live-Status direkt von OCPDB holt.
- Meldung an dich, wenn 15 Minuten keine Daten ankommen.

Ein späterer Umzug auf einen Mietserver bleibt einfach: Dienst installieren, Datenbank kopieren.

### Vorgaben von Android Auto

- App-Kategorie [`POI`](https://developer.android.com/training/cars/apps/poi); Darstellung nur über Googles Vorlagen.
- Höchstens [fünf Schritte](https://developer.android.com/training/cars/apps/library/template-restrictions) pro Aufgabe. Reine Aktualisierungen zählen nicht, solange Zeilenzahl und Zeilentitel gleich bleiben. **Die Minutenangabe gehört deshalb in die zweite Textzeile, nie in den Titel.**
- Start und Laden der Inhalte jeweils in höchstens [10 Sekunden](https://developer.android.com/docs/quality-guidelines/car-app-quality).
- Selbst installierte Apps blendet Android Auto aus, bis in den Entwickleroptionen „Unbekannte Quellen" aktiv ist. Für den Eigengebrauch reicht das; andere Nutzer brauchen den Play Store.

## 8. Phasen

| Phase | Inhalt | Fertig, wenn |
|---|---|---|
| **0. Daten prüfen** | „Belegt seit" an drei Stammstationen mit EWE-Go-App und Realität vergleichen. EnBW-Preise beim Anbieter prüfen. | Werte stimmen dort nachweislich |
| **1. Durchstich** | App-Gerüst, echte Umkreisliste am Handy und im Auto-Simulator (DHU), noch schlicht | echte Stationen mit Status erscheinen auf beiden |
| **2. Statistik** | Archiv auswerten, zuerst Schnelllader in der eigenen Region; eigener Sammler nur bei Bedarf | Vorhersage an zurückgehaltenen Wochen geprüft |
| **3. Version 1** | Karte, Details, Filter, Tarifprofil, Gestaltung nach den Mockups | auf echter Fahrt genutzt, Preise stimmen stichprobenartig |
| **4. Version 2** | Prognose, Empfehlung zum Warten, Beobachten, Favoriten | am Rückblick geprüft: „hoch" trifft deutlich öfter zu als „gering" |
| **5. Veröffentlichen** (optional) | Nutzungsbedingungen klären, Name, Datenschutzerklärung, Play Store | Google-Prüfung bestanden |

**Stand (26.12.2026): Phase 1 ist erreicht.** Echte Stationen mit Status erscheinen am Handy und im Auto-Simulator. Was für Version 1 noch fehlt, steht im [Meilenstein „Version 1"](https://github.com/mqs24d/ladesau/milestone/1).

Eine erste Prognose lässt sich sofort aus dem Archiv bauen. Für EWE Go fehlen noch Daten: Ab etwa Mitte Januar 2027 liegen vier zusammenhängende Wochen vor, dann neu prüfen.

## 9. Risiken

| Risiko | Gegenmaßnahme |
|---|---|
| OCPDB fällt aus oder wird stärker begrenzt | Quelle austauschbar halten, Mobilithek als Rückfallweg |
| Falsche oder hängende Statusmeldungen | Datenalter zeigen, unplausible Dauern aussortieren, Betreiber einzeln bewerten |
| Tarifpreise veralten | Prüfdatum anzeigen, wenige Tarife gut pflegen statt viele schlecht |
| Angezeigter Preis ist falsch | Hinweis „ohne Gewähr", verbindlich ist die App des Anbieters |
| Prognose enttäuscht | Version 1 ist auch ohne Prognose nützlich |
| Kartenanbieter fällt weg oder ändert die Bedingungen | Anbieter steht nur an einer Stelle (`BaseMap`), Liste und Markierungen gehen auch ohne Karte |
| Ablenkung beim Fahren | eine klare Aussage pro Station, Details erst auf Antippen |

## 10. Entscheidungen

**Getroffen am 26.12.2026**

- **Eigene App statt EVMap-Fork.** Ein Fork ergibt nur mit Rückfluss ins Original Sinn. Unser Umfang (neue Oberfläche, Tarife, Prognose) geht weit über die bisher übernommenen, meist kleinen Beiträge hinaus. Der Entwickler [plant außerdem ein eigenes Backend](https://github.com/ev-map/EVMap/issues/320). Die Handy-Oberfläche ist der am schwersten änderbare Teil von EVMap.
- **Startbildschirm im Auto:** Liste und Karte mit Empfehlung oben.
- **Preise nach eigenem Tarif** statt Verweis auf andere Apps.
- **Name: Ladesau.** Wortspiel: „Säule" ist auf Schwäbisch auch die kleine Sau. Logo-Idee: Ferkel, dessen Schnauze eine Steckdose und dessen Ringelschwanz das Ladekabel ist. Erste Prüfung am 26.12.2026 ohne Konflikt:
  - Marken: kein Treffer für „Ladesau" im [DPMAregister](https://register.dpma.de/DPMAregister/marke/basis) (deutsche, EU- und internationale Marken). Ähnlich klingende Marken und eine rechtliche Bewertung fehlen.
  - Domains: `ladesau.de`, `.com`, `.eu`, `.net` und `.org` waren frei, `ladesau.app` wahrscheinlich auch.
  - Apps und GitHub: keine gleichnamige App gefunden, GitHub-Konto `ladesau` nicht vergeben. Ähnlich: „Ladefuchs", ebenfalls eine Lade-App mit Tiernamen.

**Noch offen**

1. **Nur für dich oder öffentlich?** Empfehlung: zuerst privat.
2. **Archiv auswerten oder selbst sammeln?** Bewusst offen. Empfehlung: mit dem Archiv starten. Falls später ein Sammler nötig ist: Raspberry Pi 3, siehe Abschnitt 7.
3. **Welche Tarife hast du genau?** Bewusst offen. Danach richtet sich, welche Preise zuerst geprüft werden.

## Quellen

- [AFIR-Profil der Mobilithek](https://github.com/MobilithekDE/AFIR-DATEX-II-Recharging-Profil): verfügbare Felder
- [felixschirrmann/mobilithek](https://github.com/felixschirrmann/mobilithek): wie viele Datenangebote welche Felder füllen, Regeln für Ladevorgänge
- [EVMap-Quellcode](https://github.com/ev-map/EVMap) und [Installationshinweis zu Android Auto](https://github.com/ev-map/EVMap/issues/319)
