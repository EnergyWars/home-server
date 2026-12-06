# Home Server

Server für den Raspberry Pi (Hue Bridge, Shelly BLU TRV per Bluetooth, Routinen, REST-API) plus Android-App (ersetzt Lightdeck/HomeDeck, steuert über den Server oder direkt). Features stehen in `FEATURES.md`, der aktuelle Stand in `context.md` (zuerst lesen).

## Struktur

- `shared/`: API-Modelle, Routinen-Modell, `RoutineValidator` (Server und App).
- `core/`: Protokoll-Clients für Hue (CLIP v2) und Shelly BLE-RPC, von Server und App gemeinsam genutzt; Test-Fakes in `core/src/testFixtures`.
- `server/`: Ktor-Server, läuft als systemd-Dienst (`deploy/`).
- `app/`: Android-App nach `../base-project` (Skill `base-project`); Lib-Module aus `../base-project/lib`. Package und Application-ID `com.wafflehq.lightdeck` bleiben unverändert (Update über Lightdeck).

## Regeln

- Echte Bridge-Zugangsdaten (App-Key, Client-Key, echte Geräte-IPs) nie ins Repo schreiben; in Tests nur Dokumentations-Adressen (`192.0.2.x`).
- Gegen eine echte Bridge nur lesende Anfragen; nie die Bridge-Konfiguration ändern.
- Design: Skill `base-project`; nach Theme-Änderungen `./verify-theme.sh`. Farben nur über Theme/Tokens.
- Strings: Englisch in `values/*.xml`, Deutsch in `values-de/*.xml`; nie hartcodieren.
- Lightdeck-Kompatibilität nicht brechen: DataStore-Namen und -Schlüssel, Keystore-Alias, Room-Datenbank `lightdeck.db` (Migrationen mit Tests), Widget- und Worker-Klassennamen.
- Navbar-Collapse und Gemini ausschließlich über `lib:ui-core`/`lib:settings`/`lib:gemini`.
- Jede Datenbankmigration (`server/.../persistence/Migrations.kt`) braucht Tests in `PersistenceTest`.
- Versionen nur in `gradle/libs.versions.toml`, nur stabile Versionen.

## Build und Tests

`gradle build` oder `assembleDebug` niemals ohne explizite Aufforderung ausführen.

```bash
./gradlew :shared:test :core:test :core:koverVerify :server:test :server:koverVerify :app:testDebugUnitTest :app:koverVerify
```
