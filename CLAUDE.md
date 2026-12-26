# Ladesau: Regeln für Agenten

Android-App mit Android Auto, die Ladestationen mit Live-Status zeigt. Mit dem Nutzer auf Deutsch sprechen.

**Vor der Arbeit lesen:** [ARCHITEKTUR.md](ARCHITEKTUR.md) (Begriffe, Bausteine, wer wen kennen darf) und das Issue. Ziel, Datenlage und Entscheidungen stehen in [PLAN.md](PLAN.md).

## Ablauf je Issue

1. Ein Issue, ein Agent, ein Branch. Name aus Nummer und Thema, von aktuellem `origin/main`: `3-register-stationen`.
2. Jeder Agent arbeitet in einem eigenen Git-Worktree, nie im Ordner eines anderen.
3. Vor dem Start `gh pr list` ansehen. Ändert ein offener Pull Request dieselben Dateien, erst mit dem Nutzer klären, wer wartet.
4. Neue Begriffe oder Anschlüsse in `domain`, die andere brauchen, kommen als eigener kleiner Pull Request zuerst.
5. Vor dem Pull Request `origin/main` in den Branch holen und die Prüfungen unten ausführen.
6. Pull Request gegen `main`, in der Beschreibung `Closes #<Nummer>`. **Gemergt wird nur vom Nutzer**, per Squash.

Committen und pushen nur, wenn der Nutzer es für diese Aufgabe beauftragt hat. Nie direkt auf `main` pushen.

## Dateien, an denen es leicht kracht

`Wording.kt`, `NearbyStations.kt`, `NearbyList.kt`, `NearbyScreen.kt`, `LadesauApplication.kt`, `settings.gradle.kts`, `gradle/libs.versions.toml`. Hier nur das Nötige ändern, nichts nebenbei umsortieren oder umformatieren.

## Prüfen

```bash
./gradlew --parallel --continue test :app:assembleDebug :app:lintDebug :ui-phone:lintDebug :ui-car:lintDebug :ui-map:lintDebug
```

Dasselbe läuft bei jedem Pull Request auf GitHub.

**Fehlt im Worktree das Android-SDK** („SDK location not found"), `local.properties` aus dem Hauptordner kopieren:

```bash
cp "$(git worktree list --porcelain | sed -n '1s/^worktree //p')/local.properties" .
```

- Höchstens zwei Agenten gleichzeitig bauen lassen, der Rechner hat 8 GB Arbeitsspeicher. Am Ende `./gradlew --stop` nur, wenn kein anderer Agent baut.
- Emulator, Handy und Auto-Simulator nutzt immer nur ein Agent. Vorher mit `adb devices` und `pgrep -fl desktop-head-unit` nachsehen. Nur selbst gestartete Programme beenden.
- Was nicht im Simulator oder am Gerät gesehen wurde, im Pull Request so benennen.

## Inhalt

- Aufgaben und Ideen gehören in die [Issues](https://github.com/mqs24d/ladesau/issues), nicht in `PLAN.md`. Labels: Fehler, Funktion, Idee.
- Ändern sich Begriffe, Bausteine oder Festlegungen, `ARCHITEKTUR.md` im selben Pull Request anpassen.
- Das Repo ist öffentlich: keine Standorte des Nutzers, keine privaten Angaben, keine Schlüssel in Code, Tests, Issues oder Commits.
- OCPDB schonen: keine Dauerabfragen, unter 500 Einträgen bleiben. Tests nutzen die gespeicherte Antwort, nicht das Netz.
