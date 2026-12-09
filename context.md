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
- App: AGP 9.5.1, compileSdk 37 / targetSdk 36 / minSdk 26, Compose BOM 2026.09.00, Hilt 2.60.1, androidx.hilt 1.4.0, Room 2.8.5, WorkManager 2.12.0, Glance 1.2.0, DataStore, Navigation. Lib-Module `ui-core`, `navigation`, `settings`, `gemini`, `quickpicker` aus `../base-project/lib`. Tests: JUnit 4, Robolectric 4.18 (SDK 34), Compose UI Test (v2), MockWebServer3.

## Architektur

- `shared/`: `ApiRoutes`, DTOs (`model/`, u. a. `HomeSnapshotDto`, `ValveDto`, `ValveStatusDto`, `ValveLimits`, `SensorModels`, `HeatingLockModels`, `HistoryModels`), Routinen (`routine/`; `RoutineDto.triggers/conditions` ist die erste Variante, weitere in `branches`, zusammen `allBranches`), Sperr-Regeln (`heating/`: `HeatingRequest`, Auswertung, Validierung), `util/`.
- `core/` (`com.wafflehq.homeserver.core`):
  - `hue/`: `HueHttp` (TOFU-Pinning, Pin-Format `sha256/<base64>`), `HueBridgeClient`, `HuePairingClient`/`HueDiscoveryClient`/`HostValidator`, `HueCommandEncoder`, `HueSnapshotMapper` (inkl. Szenen-Vorschau), `HueController` (gemeinsame Befehlslogik für Server und App).
  - `valve/`: `BleRadio`/`GattConnector`/`GattLink`, `ShellyRpcChannel`, `ShellyValveClient`, `Advertisements` (BTHome, Kandidaten), `ValveError`/`ValveException`. Bei `UNREACHABLE` (Verbindungsaufbau oder Abbruch mitten in der Sitzung) läuft die Sitzung einmal neu, die Motor-Kalibrierung nur bei gescheitertem Verbindungsaufbau. Öffnung (`TRV.SetConfig enable=false` + `TRV.SetPosition`) Kindersicherung (`Sys.SetConfig ui.lock`, Lesen über `Sys.GetConfig`) und Motor-Kalibrierung (`TRV.Calibrate`, Verbindung schließen, `calibrationSettleMs` warten, Status über neue Verbindung, weil das Thermostat währenddessen trennt) in `ShellyValveClient`; Methodennamen laut Shelly-Doku, am echten Gerät ungeprüft. Heizstufen: `setStage` setzt `min_valve_position` und 4 °C; `setTarget`/`setPosition` setzen die Mindestöffnung auf 0; jeder Status liest zusätzlich `TRV.GetConfig` (`ValveStatusDto.mode`/`stage`, `HeatingStage` in `shared`; 4 °C ohne Mindestöffnung = Stufe 0). Ob das Ventil die Mindestöffnung auch oberhalb der Solltemperatur hält, ist am Gerät ungeprüft.
  - `sensor/`: `Bthome`, `SensorParsers` (SwitchBot Contact, BTHome-Klima), `ShellySensorClock` (Uhr des H&T Display per GATT); dauerhafte Funkmeldungen über `BleRadio.advertisements()`. `valve/ClockTime` liefert Zeit und Zeitzonen-Versatz (`Sys.SetTime`).
- Server (`server/.../server/`): `Main.kt`/`Bootstrap.kt`, `config/`, `persistence/` (Migrationen v1–v3, `HistoryRepositories.kt`, `SensorRepositories.kt`), `sensor/` (`SensorService`, `ExternalTemperatureFeeder`), `heating/HeatingLockService` (implementiert `HeatingGuard` aus `ValveService`; alle Heizbefehle laufen darüber; 3 Minuten Schonfrist nach dem Start, merkt eine vorher aktive Kindersicherung), `hue/HueService` (nutzt `HueController`, `snapshots`-Flow bei jeder Änderung), `valve/` (`BluezBleRadio` liest Geräte samt RSSI während der laufenden Suche, `ServiceData.kt` entpackt die D-Bus-`Variant`-Werte der BTHome-Daten; `PairingAgent` bestätigt als `NoInputNoOutput`-Agent nur das gerade vom Server gekoppelte Gerät, Ventil-Fehler werden in `api/ApiModule.kt` geloggt, `ValveService` mit `ValveSampleSink`), `history/` (`HistoryService`: Aufzeichnung + Berichte, Lebenszeichen `history.aliveAt` alle 5 Minuten, Lücken nach Neustart als Level −1, `HistoryCalculator`/`HistoryWindow`: Buckets in Server-Zeitzone), `routine/`, `events/`, `api/`.
- App (`app/src/main/java/com/wafflehq/lightdeck/`, Basis Lightdeck/HomeDeck):
  - Verbindungswahl: `data/connection/ControlRouting.kt` (`ConnectionMode` AUTO/SERVER/DIRECT in `SettingsRepository`, AUTO bevorzugt direkt, `RouteState` mit 60 s Direkt-Pause nach Verbindungsfehler, `allowsFallback`), `RoutedHueGateway`, `HueRouting` (liefert `Flow<HueBridgeApi?>`).
  - Hue: `data/hue/HueGateway` mit `DirectHueGateway` (core-Client) und `ServerHueGateway` (REST); `GatewayHueBridgeApi` + `DomainSnapshotMapper` (DTO → Lightdeck-Domäne, `HomeSnapshot.details` hält das DTO); `HomeRepository` (Lightdeck, Drosselung, Presets) und `HomeDataRepository` (Server-Seiten: Status, DTO-Snapshot, Server-Ventile).
  - Thermostate: `data/trv/ThermostatControl.kt` (direkt per `ShellyValveClient`, Server per API, `RoutedThermostatControl` je Adresse), `ThermostatClient` (Mutex, Widget-Listener, merkt letzte Solltemperatur und Batterie je Adresse in `TrvSettingsRepository`), `ThermostatDirectory` (Handy-Thermostat aus `TrvSettingsRepository` + Server-Ventile, Auswahl), `AndroidTrvRadio` als `GattConnector`.
  - Heizsperren im Direktweg: `GuardedThermostatControl` + `data/trv/HeatingLocks.kt` (Server-Stand, DataStore `heating_locks` als Cache, Offline-Auswertung per BLE).
  - Server-API: `data/api/*`, `data/connection/ServerConnection.kt` (Token AES-GCM).
  - UI: Lightdeck-Seiten (Zuhause, Gruppe, Heizung, Sensoren, Statistik (lokal), Einrichtung, Widgets) plus Server-Seiten (Lichter, Routinen, Editor, Ereignisse, Verlauf, Tür-/Klimasensoren, Heizsperren, Einstellungen).

## Implementierungsstand

| Feature | Status | Dateien |
|---|---|---|
| Server: Betrieb, Persistenz, Hue, Ventile, Routinen, Ereignisse, Verlauf, REST | fertig | `server/...`, `core/...`, `shared/...`, `deploy/*`, `Makefile` (deploy, health, status, logs, restart, token; Zielrechner in ignorierter `deploy.local.mk`) |
| Gemeinsame Protokoll-Clients | fertig | `core/src/main/...` |
| App: Verbindungsart Auto/Server/Direkt mit Fallback | fertig | `data/connection/*`, `data/hue/*`, `di/AppModule.kt`, `ui/settings/ConnectionModeScreen.kt` (Seite „Verbindung“) |
| App: Zuhause, Gruppen, Presets, Licht-Widgets, Statistik, Benachrichtigungen | fertig | `ui/home/*`, `ui/group/*`, `ui/widget/*`, `ui/statistics/*`, `data/history/*`, `data/widget/*`, `data/db/*` |
| App: Direkte Bridge-Einrichtung | fertig | `ui/setup/*`, `data/repository/BridgePairing.kt`, `data/settings/BridgeSettingsRepository.kt` |
| App: Heizung (mehrere Thermostate, Handy/Server, Ventil-Kalibrierung), Heizungs-Widget | fertig | `ui/heating/*` (Kalibrierung: `ValveCalibration.kt`), `data/trv/*`, `data/widget/HeatingWidgetSync.kt`, `di/TrvModule.kt` |
| Heizstufen 0–5 (auch als Routine-Aktion `valve_stage`), Betriebsart-Anzeige, Batteriestand | fertig | `shared/.../ValveModels.kt`, `core/.../ShellyValveClient.kt`, `server/.../valve/ValveService.kt`, `api/Routes.kt`, `data/trv/*`, `ui/heating/*`, `ui/widget/HeatingWidget.kt`, `domain/widget/HeatingWidgetDisplay.kt` |
| App: Sensoren (inkl. Empfindlichkeit, Teilsensoren) | fertig | `ui/sensors/*` |
| App: Lichter (alle Fähigkeiten), Routinen + KI, Ereignisse, Server-Verlauf | fertig | `ui/lights/*`, `ui/routines/*`, `ui/events/*`, `ui/history/*`, `domain/light/*`, `domain/routine/*` |
| Tür- und Klimasensoren | fertig (Hardware ungeprüft) | `core/.../sensor/*`, `server/.../sensor/*`, `ui/blesensors/*`, `ui/history/*` |
| Dashboard (Startseite, Karten anpassbar, Fensterkarte), interaktive Diagramme, Temperaturfarben | fertig | `ui/home/Dashboard*.kt`, `domain/dashboard/DashboardLayout.kt` (Reihenfolge, Karten- und Einzelelement-Sichtbarkeit, Speicherung in `SettingsRepository.dashboardLayout`; Widget liest sie in `ui/widget/DashboardWidget.kt`, Änderungen aktualisieren das Widget über `HomeViewModel`), `domain/climate/TemperatureScale.kt`, `ui/statistics/{ChartSelection,LineChart,StatisticsCharts}.kt`, `ui/theme/Theme.kt` (`temperatureColors`) |
| Widgets Dashboard und Heizstufe (mit Popup) | fertig | `ui/widget/{DashboardWidget,HeatingStageWidget,HeatingStageActivity}.kt`, `ui/heating/HeatingStagePopup.kt`, `data/widget/Dashboard*.kt`, `domain/widget/{DashboardWidgetState,HeatingIcon}.kt` |
| Effektive Temperatur und Temperatur am Ventil (`ValveDto.externalCelsius`) | fertig | `server/.../ExternalTemperatureFeeder.kt`, `ThermostatDirectory.roomTemperature`, `ui/heating/*`, `data/widget/*` |
| Sensoren am Handy (vom Server übernommen), Uhr stellen, Thermostat zusätzlich am Handy koppeln | fertig (Hardware ungeprüft) | `data/sensor/SensorRegistry.kt`, `ui/blesensors/*`, `ui/heating/*`, `core/.../ShellySensorClock.kt`, `core/.../ClockTime.kt` |
| Heizsperren, externer Raumfühler | fertig (Hardware ungeprüft) | `shared/.../heating/*`, `server/.../heating/*`, `data/trv/HeatingLocks.kt`, `ui/locks/*`, `ui/heating/*` |
| App: Einstellungen (Verbindung, Hue Bridge, Server & Standort, Anzeige mit Farben, Gemini, Über die App) | fertig | `ui/settings/*`, `ui/navigation/AppNavHost.kt`, `ui/components/AppDrawer.kt` |
| Theme, Navbar-Collapse | fertig | `ui/theme/*`, `verify-theme.sh`, `theme-hashes.sha256`, `styling-exceptions.md` |

## Tests

- Server/Shared/Core: `*/src/test`; Core-Fakes in `core/src/testFixtures` (auch von der App genutzt). Kover-Minimum 80 %.
- App: Kover-Minimum 80 % (ausgeschlossen: Application, Activity, DI, Theme, Farb-Katalog, Widgets/Worker, Android-BLE-Adapter, generierter Code). Test-Hilfen in `testutil/`: `ServerHomeFixture` (Datenschicht im Server-Modus), `ThermostatHarness` (Thermostat-Routing mit `FakeTrvRadio` und `FakeHomeServerApi`), `FakeApiFactory.source()`. App-Fixture `hue/lightdeck-resources.json` (Name unterscheidet sich vom Core-Fixture). Dialoge mit Textfeldern werden unter Robolectric ab etwa 360 dp Breite nie idle; Tests mit solchen Dialogen nutzen deshalb `w320dp` mit mehr Höhe (z. B. `RoutineEditorScreenTest`: `w320dp-h1200dp`).
