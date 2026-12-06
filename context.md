# context.md – Home Server

Nur aktueller Stand, keine Historie. Bei Widersprüchen hat `CLAUDE.md` Vorrang. Nach jeder Funktions-Änderung pflegen und kürzen.

## Aufbau eines Projektes

- `FEATURES.md` im Projektstamm: alle Features vollständig, erst nach Abschluss eines Features aktualisieren, nur bei Bedarf nachschlagen; projektspezifische Ausnahmen dort vermerken.
- `CLAUDE.md`: keine Feature-Beschreibungen.
- `.gitignore` im Projektstamm, laufend befüllen.
- `context.md`: zuerst lesen; Implementierungsstand, Dateistruktur, Architekturentscheidungen, Zuordnung Feature → Dateien; nach jeder Codeänderung aktualisieren, nur aktueller Stand, möglichst kurz.

## Stack

Gradle 9.9.1 (Wrapper `gradlew` → `gradlew_` im systemd-Slice wie base-project), Kotlin 2.4.21, JVM 17, Kover 0.9.11.

- Server: Ktor 3.6.2 (CIO, Bearer-Auth, SSE), kotlinx-serialization 1.13.0, SQLite (sqlite-jdbc 3.54.1.0), bluez-dbus 0.3.5 + dbus-java 5.2.2 (BLE), Logback 1.6.8. Tests: JUnit 6, Ktor testApplication, MockWebServer3.
- Core: OkHttp 5.5.1 (+ okhttp-sse), Coroutines, Serialization; `java-test-fixtures` liefert Fakes für Server- und App-Tests.
- App: AGP 9.5.1, compileSdk 37 / targetSdk 36 / minSdk 26, Compose BOM 2026.09.00, Hilt 2.60.1, androidx.hilt 1.4.0, Room 2.8.5, WorkManager 2.12.0, Glance 1.2.0, DataStore, Navigation. Lib-Module `ui-core`, `navigation`, `settings`, `gemini` aus `../base-project/lib`. Tests: JUnit 4, Robolectric 4.18 (SDK 34), Compose UI Test (v2), MockWebServer3.

## Architektur

- `shared/`: `ApiRoutes`, DTOs (`model/`, u. a. `HomeSnapshotDto`, `ValveDto`, `ValveStatusDto`, `ValveLimits`), Routinen (`routine/`), `util/`.
- `core/` (`com.wafflehq.homeserver.core`):
  - `hue/`: `HueHttp` (TOFU-Pinning, Pin-Format `sha256/<base64>`), `HueBridgeClient`, `HuePairingClient`/`HueDiscoveryClient`/`HostValidator`, `HueCommandEncoder`, `HueSnapshotMapper` (inkl. Szenen-Vorschau), `HueController` (gemeinsame Befehlslogik für Server und App).
  - `valve/`: `BleRadio`/`GattConnector`/`GattLink`, `ShellyRpcChannel`, `ShellyValveClient`, `Advertisements` (BTHome, Kandidaten), `ValveError`/`ValveException`. Öffnung (`TRV.SetConfig enable=false` + `TRV.SetPosition`) und Kindersicherung (`Sys.SetConfig ui.lock`) in `ShellyValveClient`; Methodennamen laut Shelly-Doku, am echten Gerät ungeprüft.
- Server (`server/.../server/`): `Main.kt`/`Bootstrap.kt`, `config/`, `persistence/` (Migrationen), `hue/HueService` (nutzt `HueController`), `valve/` (`BluezBleRadio`, `ValveService`), `routine/`, `events/`, `api/`.
- App (`app/src/main/java/com/wafflehq/lightdeck/`, Basis Lightdeck/HomeDeck):
  - Verbindungswahl: `data/connection/ControlRouting.kt` (`ConnectionMode` AUTO/SERVER/DIRECT in `SettingsRepository`, `RouteState` mit 60 s Server-Pause nach Verbindungsfehler, `allowsFallback`), `RoutedHueGateway`, `HueRouting` (liefert `Flow<HueBridgeApi?>`).
  - Hue: `data/hue/HueGateway` mit `DirectHueGateway` (core-Client) und `ServerHueGateway` (REST); `GatewayHueBridgeApi` + `DomainSnapshotMapper` (DTO → Lightdeck-Domäne, `HomeSnapshot.details` hält das DTO); `HomeRepository` (Lightdeck, Drosselung, Presets) und `HomeDataRepository` (Server-Seiten: Status, DTO-Snapshot, Server-Ventile).
  - Thermostate: `data/trv/ThermostatControl.kt` (direkt per `ShellyValveClient`, Server per API, `RoutedThermostatControl` je Adresse), `ThermostatClient` (Mutex, Widget-Listener), `ThermostatDirectory` (Handy-Thermostat aus `TrvSettingsRepository` + Server-Ventile, Auswahl), `AndroidTrvRadio` als `GattConnector`.
  - Server-API: `data/api/*`, `data/connection/ServerConnection.kt` (Token AES-GCM).
  - UI: Lightdeck-Seiten (Zuhause, Gruppe, Heizung, Sensoren, Statistik, Einrichtung, Widgets) plus Server-Seiten (Lichter, Routinen, Editor, Ereignisse, Server-Einstellungen, Verbindungsart).

## Implementierungsstand

| Feature | Status | Dateien |
|---|---|---|
| Server: Betrieb, Persistenz, Hue, Ventile, Routinen, Ereignisse, REST | fertig | `server/...`, `core/...`, `shared/...`, `deploy/*`, `Makefile` (deploy, health, status, logs, restart, token) |
| Gemeinsame Protokoll-Clients | fertig | `core/src/main/...` |
| App: Verbindungsart Auto/Server/Direkt mit Fallback | fertig | `data/connection/*`, `data/hue/*`, `di/AppModule.kt`, `ui/settings/ConnectionModeScreen.kt` |
| App: Zuhause, Gruppen, Presets, Licht-Widgets, Statistik, Benachrichtigungen | fertig | `ui/home/*`, `ui/group/*`, `ui/widget/*`, `ui/statistics/*`, `data/history/*`, `data/widget/*`, `data/db/*` |
| App: Direkte Bridge-Einrichtung | fertig | `ui/setup/*`, `data/repository/BridgePairing.kt`, `data/settings/BridgeSettingsRepository.kt` |
| App: Heizung (mehrere Thermostate, Handy/Server), Heizungs-Widget | fertig | `ui/heating/*`, `data/trv/*`, `data/widget/HeatingWidgetSync.kt`, `di/TrvModule.kt` |
| App: Sensoren (inkl. Empfindlichkeit, Teilsensoren) | fertig | `ui/sensors/*` |
| App: Lichter (alle Fähigkeiten), Routinen + KI, Ereignisse | fertig | `ui/lights/*`, `ui/routines/*`, `ui/events/*`, `domain/light/*`, `domain/routine/*` |
| App: Einstellungen (Server, Verbindungsart, Bridges, Optionen, Anzeige, Farben, Gemini, Lizenzen) | fertig | `ui/settings/*`, `ui/navigation/AppNavHost.kt`, `ui/components/AppDrawer.kt` |
| Theme, Navbar-Collapse | fertig | `ui/theme/*`, `verify-theme.sh`, `theme-hashes.sha256`, `styling-exceptions.md` |

## Tests

- Server/Shared/Core: `*/src/test`; Core-Fakes in `core/src/testFixtures` (auch von der App genutzt). Kover-Minimum 80 %.
- App: Kover-Minimum 80 % (ausgeschlossen: Application, Activity, DI, Theme, Farb-Katalog, Widgets/Worker, Android-BLE-Adapter, generierter Code). Test-Hilfen in `testutil/`: `ServerHomeFixture` (Datenschicht im Server-Modus), `ThermostatHarness` (Thermostat-Routing mit `FakeTrvRadio` und `FakeHomeServerApi`), `FakeApiFactory.source()`. App-Fixture `hue/lightdeck-resources.json` (Name unterscheidet sich vom Core-Fixture). Compose-Tests ohne hohe Bildschirm-Qualifier.
