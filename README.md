# Home Server

Ein Server für den Raspberry Pi, der dauerhaft läuft:

- Er steuert die **Philips Hue Bridge** (CLIP v2) und findet alle Geräte automatisch.
- Er spricht das **Shelly BLU TRV** (Heizkörperventil) per Bluetooth LE an.
- Er führt **Routinen** aus (Zeit, Sonnenstand, Bewegung, Helligkeit, Temperatur, Taster und Lichtzustand, frei kombinierbar).
- Alles ist über eine **REST-API** steuerbar.

Zum Server gehört die Android-App „HomeDeck“ (`app/`). Sie ersetzt Lightdeck und steuert wahlweise über den Server oder direkt (Hue Bridge im WLAN, Thermostat per Bluetooth).

## Module

| Modul | Inhalt |
|---|---|
| `shared/` | API-Modelle, Routinen-Modell und Validierung (von Server und App gemeinsam genutzt) |
| `core/` | Protokoll-Clients für Hue (CLIP v2) und Shelly BLE-RPC (von Server und App gemeinsam genutzt) |
| `server/` | Ktor-Server (Hue, BLE, Routinen-Engine, SQLite, REST/SSE) |
| `app/` | Android-App „HomeDeck“ (Jetpack Compose, WaffleHQ-Theme), Application-ID `com.wafflehq.lightdeck` |
| `deploy/` | systemd-Unit, Installationsskript und Beispiel-Konfiguration |

## Update per Make

`make deploy` baut das Paket, kopiert es per SSH auf den Server (`SERVER_HOST`, Standard `pi@raspberrypi.local`; eigenes Ziel in der nicht eingecheckten Datei `deploy.local.mk`, z. B. `SERVER_HOST = user@192.0.2.10`), installiert es und prüft `/health`. Weitere Ziele: `make deploy-only` (vorhandenes Paket), `make health`, `make status`, `make logs`, `make restart`, `make token`.

## Raspberry Pi einrichten

Voraussetzungen:

- Raspberry Pi OS (Bookworm oder neuer) mit BlueZ (`bluetoothd`).
- Java 17 oder neuer (das Installationsskript installiert bei Bedarf `openjdk-21-jre-headless`).

1. Paket bauen (auf dem Entwicklungsrechner):
   ```bash
   ./gradlew :server:distTar
   ```
   Ergebnis: `server/build/distributions/home-server-1.0.0.tar`.
2. `home-server-1.0.0.tar` und den Ordner `deploy/` auf den Pi kopieren:
   ```bash
   scp -r server/build/distributions/home-server-1.0.0.tar deploy pi@raspberrypi:~
   ```
3. Auf dem Pi installieren:
   ```bash
   sudo ./deploy/install.sh home-server-1.0.0.tar
   ```
   Das Skript erledigt Folgendes:
   - legt den Systembenutzer `homeserver` an (Gruppe `bluetooth`);
   - installiert nach `/opt/home-server`, Daten liegen in `/var/lib/home-server`;
   - startet den Dienst `home-server.service`.
4. API-Token für die App auslesen:
   ```bash
   sudo cat /var/lib/home-server/api-token
   ```

Die Konfiguration steht in `/etc/home-server/home-server.env`:

| Variable | Standard | Bedeutung |
|---|---|---|
| `HOME_SERVER_HOST` | `0.0.0.0` | Bind-Adresse |
| `HOME_SERVER_PORT` | `8080` | Port |
| `HOME_SERVER_DATA_DIR` | `data` | Datenverzeichnis (SQLite, Token) |
| `HOME_SERVER_API_TOKEN` | – | Eigenes Token (mind. 24 Zeichen); leer = automatisch erzeugt |
| `HOME_SERVER_BLUETOOTH` | `true` | Bluetooth aktivieren |
| `HOME_SERVER_BT_ADAPTER` | – | Adapter, z. B. `hci0` |
| `HOME_SERVER_BLE_CHUNK` | `20` | GATT-Schreibblockgröße (20–512) |
| `HOME_SERVER_ALEXA_PORT` | `80` | Port der Alexa-Bridge (Hue-Emulation); `0` schaltet sie ab |

Nach einer Änderung den Dienst neu starten: `sudo systemctl restart home-server`. Logs: `journalctl -u home-server -f`.

### Bluetooth-Kopplung des Ventils

Normalerweise koppelt der Server das Ventil selbst (`POST /api/v1/valves`). Lehnt BlueZ die Kopplung ab, koppelst du einmalig von Hand und fügst das Ventil danach über die App hinzu:

```bash
bluetoothctl
scan le
pair AA:BB:CC:DD:EE:FF
trust AA:BB:CC:DD:EE:FF
```

## Hue Bridge koppeln

Entweder in der App unter *Einstellungen → Hue Bridge*, oder über die API:

1. `POST /api/v1/hue/discover` liefert die Bridges im Netz.
2. Den Link-Knopf an der Bridge drücken.
3. `POST /api/v1/hue/pair` mit `{"host":"192.168.x.y"}`.

Das TLS-Zertifikat der Bridge wird beim ersten Kontakt gepinnt (Trust on first use).

## REST-API

- `GET /health` ist öffentlich.
- Alle anderen Endpunkte brauchen den Header `Authorization: Bearer <token>`.
- Fehler kommen als `{"code":"…","message":"…","details":[…]}`.

| Bereich | Endpunkte |
|---|---|
| Server | `GET /api/v1/status`, `GET/PUT /api/v1/settings` |
| Bridge | `GET/DELETE /api/v1/hue/bridge`, `POST /api/v1/hue/discover`, `POST /api/v1/hue/pair`, `POST /api/v1/hue/app-key`, `POST /api/v1/hue/refresh` |
| Hue | `GET /api/v1/hue/snapshot`, `GET /api/v1/devices`, `GET /api/v1/lights[/{id}]`, `PUT /api/v1/lights/{id}/state`, `GET /api/v1/groups`, `PUT /api/v1/groups/{id}/state`, `GET /api/v1/scenes`, `POST /api/v1/scenes/{id}/recall?brightness=&transitionMs=`, `GET /api/v1/sensors/motion[/{id}]`, `PATCH /api/v1/sensors/motion/{id}`, `GET /api/v1/buttons` |
| Ventile | `GET/POST /api/v1/valves`, `POST /api/v1/valves/scan`, `GET/PATCH/DELETE /api/v1/valves/{mac}`, `POST /api/v1/valves/{mac}/refresh`, `PUT /api/v1/valves/{mac}/target`, `PUT /api/v1/valves/{mac}/stage` (Heizstufe 0–5), `POST/DELETE /api/v1/valves/{mac}/boost`, `GET/PUT /api/v1/valves/{mac}/offset`, `PUT/DELETE /api/v1/valves/{mac}/position` (feste Öffnung / zurück zur Temperaturregelung), `PUT /api/v1/valves/{mac}/lock` (Kindersicherung), `POST /api/v1/valves/{mac}/calibrate` (Motor-Kalibrierung neu anstoßen, dauert ca. 10 s), `POST /api/v1/valves/{mac}/clock` (Uhr auf Serverzeit stellen) |
| Routinen | `GET/POST /api/v1/routines`, `POST /api/v1/routines/validate`, `GET/PUT/DELETE /api/v1/routines/{id}`, `POST /api/v1/routines/{id}/run` |
| Ereignisse | `GET /api/v1/events?limit=&before=&source=`, `GET /api/v1/events/stream` (Server-Sent Events) |
| Verlauf | `GET /api/v1/history/lights?from=&to=&resolution=hour\|day`, `GET /api/v1/history/valves?from=&to=&resolution=hour\|day`, `GET /api/v1/history/sensors?from=&to=&resolution=hour\|day` |
| Funksensoren | `GET/POST /api/v1/ble-sensors`, `POST /api/v1/ble-sensors/scan`, `PATCH/DELETE /api/v1/ble-sensors/{mac}`, `PUT /api/v1/valves/{mac}/external-sensor` |
| Heizsperren | `GET/POST /api/v1/heating-locks`, `PUT/DELETE /api/v1/heating-locks/{id}`, `GET /api/v1/heating-lock-status` |
| Alexa | `GET/PUT /api/v1/alexa` (Bridge-Zustand und virtuelle Lampen) |
| Variablen | `GET/PUT /api/v1/variables` (ganze Liste; ein `PUT` übernimmt neue Werte in alle Routinen und Heizsperren, die sie verwenden) |

Beispiel:

```bash
curl -H "Authorization: Bearer $TOKEN" -X PUT -H 'Content-Type: application/json' \
  -d '{"on":true,"brightness":60,"mirek":300}' http://raspberrypi:8080/api/v1/groups/<id>/state
```

## Alexa

Der Server kann sich im Heimnetz als Hue Bridge ausgeben, damit Alexa ihn findet:

1. In der App unter „Alexa“ die Bridge einschalten und „Alle Lampen, Räume und Heizungen hinzufügen“ antippen (oder Geräte einzeln anlegen).
2. Dem Raspberry Pi das Lauschen auf Port 80 erlauben: `deploy/home-server.service` setzt dafür `AmbientCapabilities=CAP_NET_BIND_SERVICE`; nach einem Update `sudo systemctl daemon-reload && sudo systemctl restart home-server`. Alternativ `HOME_SERVER_ALEXA_PORT` ändern (Alexa erwartet aber Port 80).
3. In der Alexa-App „Geräte suchen“ oder sagen: „Alexa, finde meine Geräte“. Alexa muss im selben Netz wie der Pi sein (UDP 1900 und TCP 80 dürfen nicht blockiert sein).

Nur zugeordnete Befehle wirken. Eine Heizung ist als Lampe angelegt: „an“ = 23 °C, „aus“ = 4 °C, Prozent = minimale Ventilöffnung.

## Android-App

### Update über Lightdeck

Die App nutzt die Application-ID `com.wafflehq.lightdeck` und installiert sich als Update über Lightdeck. Presets, Statistik, Bridge-Kopplung, gekoppeltes Thermostat und Einstellungen bleiben erhalten. Dafür muss die App mit **demselben Signaturschlüssel** wie Lightdeck signiert sein (`RELEASE_*` in `local.properties`). Sonst lehnt Android das Update ab, und Lightdeck müsste vorher deinstalliert werden (die Daten gehen dann verloren).

### Verbindungsart

Unter *Einstellungen → Verbindung*:

- **Automatisch** (Standard): direkt vom Handy, sonst über den Server.
- **Nur Server**: alles über den Raspberry Pi.
- **Nur direkt**: wie früher Lightdeck, ohne Server.

Routinen und Ereignisse brauchen immer den Server.

### Mit dem Server verbinden

1. *Einstellungen → Verbindung* öffnen.
2. Die Server-URL eintragen, z. B. `http://raspberrypi:8080`. Ohne Schema wird `http://` angenommen.
3. Das API-Token aus `/var/lib/home-server/api-token` eintragen und *Verbinden* tippen.
4. Die Bridge des Servers unter *Einstellungen → Hue Bridge → Server* koppeln, falls noch nicht geschehen.

Für den direkten Betrieb koppelst du die Bridge unter *Einstellungen → Hue Bridge → Dieses Handy* und das Thermostat auf der Seite *Heizung*.

Für die KI-Erstellung von Routinen unter *Einstellungen → KI-Assistent* einen eigenen Gemini-API-Schlüssel hinterlegen.

## Entwicklung

```bash
./gradlew :shared:test :core:test :core:koverVerify :server:test :server:koverVerify
./gradlew :app:testDebugUnitTest :app:koverVerify
./gradlew :server:run
./verify-theme.sh
```

## Quellen

- Philips Hue CLIP API v2: https://developers.meethue.com/develop/hue-api-v2/
- Shelly BLU TRV (BLE-RPC): https://shelly-api-docs.shelly.cloud/docs-ble/Devices/trv/
- BTHome: https://bthome.io/format/
- Schrift Geist (SIL Open Font License 1.1): https://github.com/vercel/geist-font
- Material Symbols / Icons (Apache 2.0): https://fonts.google.com/icons
- Hintergrund: https://wikipedia.com/wiki/Philips_Hue, https://shelly.com/blogs/documentation/shelly-blu-trv
