# Features – Home Server

Raspberry-Pi-Server für Philips Hue, Shelly BLU TRV, SwitchBot-Türsensor und Shelly BLU H&T plus Android-App „HomeDeck“ (ersetzt Lightdeck). Die App steuert über den Server oder direkt (Peer-to-Peer).

## Server (Raspberry Pi)

### Betrieb
- Läuft dauerhaft als systemd-Dienst `home-server.service` mit dem Systembenutzer `homeserver` (Gruppe `bluetooth`). Installation über `deploy/install.sh`. Update per `make deploy` (Build, SSH-Kopie, Installation, Health-Check); `install.sh` installiert Java 21 und aktiviert Bluetooth (rfkill) bei Bedarf.
- Konfiguration per Umgebung (`/etc/home-server/home-server.env`): Host, Port, Datenverzeichnis, API-Token, Bluetooth an/aus, Adapter, GATT-Blockgröße, Port der Alexa-Bridge (`HOME_SERVER_ALEXA_PORT`, Standard 80, 0 = aus).
- Beim Start loggt der Server die erreichbaren Netzwerk-URLs (LAN-IPs) und lauscht standardmäßig auf allen Schnittstellen.
- Das API-Token wird beim ersten Start erzeugt (`<Datenverzeichnis>/api-token`), wenn keins vorgegeben ist. Ein eigenes Token braucht mindestens 24 Zeichen.
- SQLite-Datenbank mit versionierten Migrationen für Einstellungen, Routinen, Ventile, Funksensoren, Heizsperren, Ereignisse und Verlauf (Licht, Ventilöffnung, Sensoren).
- Server-Einstellungen: Standort (Breite und Länge, für Sonnenauf- und -untergang), Abfrageintervall, Aufbewahrungsdauer der Ereignisse.

### Philips Hue Bridge (CLIP v2)
- Findet Bridges automatisch im Netz und koppelt über den Link-Knopf. Alternativ lässt sich ein vorhandener App-Key übernehmen. Bridge trennen ist möglich.
- Das TLS-Zertifikat wird beim ersten Kontakt gepinnt (Trust on first use).
- Erkennt alle Geräte automatisch: Geräte, Lichter, Räume, Zonen, Szenen, Bewegungsmelder und Taster.
- Hält den Zustand aktuell, über den Eventstream der Bridge und zusätzlich per Abfrage.
- **Lichter** (alle CLIP-v2-Fähigkeiten, die das Gerät meldet, z. B. Hue-Lampen mit Farbverlauf):
  - ein/aus, Helligkeit (absolut oder relativ), Farbtemperatur, Farbe (xy);
  - Farbverlauf mit mehreren Punkten und Verlaufsmodus;
  - Effekte, zeitgesteuerte Effekte (z. B. Sonnenaufgang), Dynamik-Geschwindigkeit;
  - Alert, Signale, Übergangszeit, Einschaltverhalten.
- **Räume und Zonen:** ein/aus, Helligkeit, Farbe und Farbtemperatur für die ganze Gruppe.
- **Szenen:** abrufen, optional mit Helligkeit und Übergangszeit.
- **Bewegungsmelder:** Bewegung, Helligkeit (Lux), Temperatur und Batterie. Einstellbar sind Melder an/aus, Empfindlichkeit, Temperatur- und Lichtsensor an/aus.
- **Taster:** das letzte Ereignis (kurz, lang, losgelassen …) wird erfasst.

### Shelly BLU TRV (Bluetooth LE)
- Sucht Ventile in der Nähe (BTHome-Advertisements) und koppelt sie über BlueZ.
- Liest den Status: Ist- und Solltemperatur, Ventilposition, Batterie, Montage- und Kalibrierungszustand, letzte Fehler.
- Steuerung:
  - Solltemperatur setzen (schaltet die Temperaturregelung ein und setzt die Mindestöffnung auf 0 %);
  - Heizstufe 0–5 setzen (`PUT /valves/{adresse}/stage`): Solltemperatur 4 °C und Mindestöffnung des Ventils 0 / 15 / 25 / 35 / 50 / 99 % (`min_valve_position`);
  - Boost starten (mit Dauer) und stoppen;
  - Temperatur-Korrektur (Offset) lesen und setzen;
  - Ventil-Kalibrierung (Motor-Endpunkte) neu anstoßen (`POST /valves/{adresse}/calibrate`, `TRV.Calibrate`); der Server wartet danach 10 Sekunden, weil das Ventil währenddessen nicht antwortet, und liefert dann den neuen Status;
  - feste Ventilöffnung 0–100 % (schaltet die Temperaturregelung des Thermostats ab, `PUT /valves/{adresse}/position`) und Rückkehr zur Temperaturregelung (`DELETE` auf denselben Pfad);
  - Kindersicherung (Drehring gesperrt) an/aus (`PUT /valves/{adresse}/lock`). Für eine Sperrzeit lässt sich die Kindersicherung per Routine zu einer Uhrzeit setzen und später wieder lösen; „Ventil zu“ in der Sperrzeit geht über die feste Öffnung 0 %.
- Verwaltung: Ventile umbenennen und entfernen. Der Status wird regelmäßig abgefragt.

- **Externer Raumfühler:** Jedem Ventil lässt sich ein Sensor mit Temperatur zuweisen. Der Server sendet dessen Wert an das Ventil (`TRV.SetExternalTemperature`): bei Änderungen ab 0,3 °C (höchstens alle 2 Minuten), sonst alle 15 Minuten. Liefert der Sensor länger als 30 Minuten nichts, regelt das Ventil wieder mit dem eingebauten Fühler.
- **Uhr stellen:** `POST /valves/{adresse}/clock` setzt die Uhr des Thermostats auf Zeit und Zeitzone des Servers (`Sys.SetTime`).

### Tür- und Klimasensoren (Bluetooth LE)
- **SwitchBot Contact Sensor:** offen/geschlossen (auch „zu lange offen“ zählt als offen), Bewegung, hell/dunkel, Tastendruck, Batterie.
- **Shelly BLU H&T Display ZB** (BTHome v2): Temperatur, Luftfeuchtigkeit, Helligkeitsstufe (dunkel/dämmrig/hell), Tastendruck, Batterie; Lux nur, falls das Gerät es sendet.
- Der Server empfängt die Funkmeldungen dauerhaft, ohne Kopplung und ohne Cloud. Suchen, hinzufügen, umbenennen, entfernen. Nach 30 Minuten ohne Signal gilt ein Sensor als veraltet; seine Werte gelten dann in Routinen und Sperren als unbekannt.
- Verlauf je Sensor: Temperatur, Feuchte, Öffnungsdauer und Anzahl Öffnungen.

### Heizsperren
- Frei konfigurierbare Regeln, die das Heizen verhindern, solange ihre Bedingungen zutreffen (z. B. Fenster offen).
- Je Sperre: Name, aktiv, eine oder mehrere Bedingungen (dieselben wie bei Routinen, mit Klammern; oberste Ebene wahlweise „mindestens eine“ oder „alle“), alle oder ausgewählte Thermostate, Verzögerung beim Sperren und beim Freigeben (je bis 1 Stunde), Verhalten (Frostschutz 4 °C oder Ventil ganz schließen), vorherige Einstellung danach wiederherstellen, Drehknopf sperren (eine schon vorher aktive Kindersicherung bleibt danach an), auch sperren, wenn der Sensor nichts sendet oder veraltet ist.
- Während der Sperre werden alle heizenden Befehle abgelehnt (API `409 heating_locked`): Solltemperatur über 4 °C, Heizstufe über 0, feste Öffnung über 0 %, Boost, Rückkehr zur Regelung, Kalibrierung – egal ob von App, Widget, Routine oder API. Absenken bleibt erlaubt.
- Beim Sperren schaltet der Server die betroffenen Ventile aus. Gesperrte Ventile prüft er mindestens alle 5 Minuten; am Drehknopf vorgenommene Änderungen werden dabei zurückgesetzt.
- Wer während der Sperre selbst „aus“ wählt, bekommt danach nichts wiederhergestellt.
- Aktive Sperren überstehen einen Neustart; in den ersten 3 Minuten danach gibt der Server keine Sperre frei, damit Sensoren und Ventile erst wieder Werte liefern können. Fehler in der Auswertung werden protokolliert, die Auswertung läuft weiter.

### Alexa-Bridge (Hue-Emulation)
- Der Server gibt sich im LAN als Philips-Hue-Bridge (v1-API) aus. Alexa (Echo mit Hue-Unterstützung) findet ihn per Gerätesuche über SSDP/UPnP (UDP 1900) und liest `/description.xml` sowie `/api/...` auf Port 80 (`HOME_SERVER_ALEXA_PORT`). Der Dienst darf dafür niedrige Ports belegen (`AmbientCapabilities=CAP_NET_BIND_SERVICE`). Läuft die Bridge nicht (z. B. Port belegt), startet der restliche Server trotzdem.
- Die Bridge ist standardmäßig aus und wird in der App eingeschaltet; solange sie aus ist, antwortet sie weder auf Suchanfragen noch auf HTTP. Bridge-Kennung (zufällige MAC mit dem Hue-Präfix `00:17:88`, ohne das Echo die Bridge ignoriert; ältere Kennungen ohne Präfix werden einmalig ersetzt) und Geräte-IDs bleiben dauerhaft gleich; gelöschte IDs werden nie wiederverwendet. Jede HTTP-Anfrage an die Bridge (bei Schaltbefehlen mit Inhalt), jede ausgeführte Aktion und jede beantwortete SSDP-Suche wird geloggt.
- Alexa sieht nur „virtuelle Lampen“, die explizit konfiguriert sind (bis zu 50, Name bis 32 Zeichen, eindeutig). Pro Lampe werden die fünf Alexa-Befehle Einschalten, Ausschalten, Helligkeit, Farbe und Farbtemperatur mit je bis zu 8 Aktionen belegt. Nicht belegte Befehle bewirken nichts. Der Lampentyp für Alexa folgt aus den belegten Befehlen: Farbe und Farbtemperatur = Farblampe mit Weißtönen (`Extended color light`), nur Farbe = Farblampe, nur Farbtemperatur = Weißtonlampe, nur Helligkeit = dimmbare Lampe, sonst schaltbare Steckdose. Parameter eines nicht belegten Befehls und alle übrigen Parameter (z. B. Effekte) werden mit einem Hue-Fehler abgelehnt.
- Aktionen: Lampe an/aus/Helligkeit/Farbe/Farbtemperatur, Raum oder Zone an/aus/Helligkeit/Farbe/Farbtemperatur, Szene aktivieren, Heizung auf feste Temperatur (4–30 °C), Heizung: minimale Ventilöffnung (fester Wert oder Helligkeit von Alexa). „Helligkeit von Alexa“ (1–254) wird in 0–100 % umgerechnet. Farben kommen von Alexa als `xy` oder als Farbton/Sättigung (`hue`/`sat`, fehlender Teil aus der aktuellen Farbe) und gehen als `xy` an Lampe oder Raum; Farbtemperaturen (`ct`) werden auf 153–500 Mirek und bei Lampen auf deren eigenen Bereich begrenzt.
- Heizung als Lampe (Standardzuordnung): An = Solltemperatur 23 °C, Aus = 4 °C, Helligkeit = minimale Ventilöffnung in Prozent. Das Setzen der Solltemperatur stellt die minimale Öffnung immer auf 0; An und Aus setzen sie also stets auf 0. Heizsperren gelten auch hier (Befehle während einer Sperre werden abgelehnt und protokolliert).
- Alexa sendet beim Dimmen meist zusätzlich „an“: Ist die Lampe laut echtem Zustand (nicht dem für Alexa gemeldeten) schon an, wird die An-Aktion dann übersprungen (die Solltemperatur bleibt); ist sie aus, läuft zuerst „an“, dann die Helligkeit. Dasselbe gilt für „an“ zusammen mit Farbe oder Farbtemperatur. „Aus“ zusammen mit Helligkeit, Farbe oder Farbtemperatur führt nur die Aus-Aktion aus.
- Zustand für Alexa: Lampe/Raum aus dem Hue-Zustand, Heizung „an“, wenn sie heizt (Solltemperatur über 4 °C oder Mindestöffnung über 0 %), Helligkeit = Mindestöffnung. Befehle werden sofort bestätigt und danach nacheinander im Hintergrund ausgeführt (BLE dauert Sekunden); Fehler einzelner Aktionen werden protokolliert, die übrigen laufen weiter. Damit Alexa den Befehl nicht als „Gerät reagiert nicht“ wertet, meldet die Bridge nach einem Befehl 30 Sekunden lang den angeforderten Zustand (an/aus, Helligkeit, Farbe genau in der von Alexa gesendeten Form, Farbtemperatur) und danach wieder den echten; schlägt eine Aktion fehl, gilt sofort wieder der echte Zustand.
- Die Hue-Kennungen (Hersteller „Royal Philips Electronics“, Modelle `BSB002`, `LCT015`, `LLC020`, `LTW001`, `LWB010`, `LOM001`) sind nötig, damit Alexa die Bridge akzeptiert; es gibt keine Anmeldung (jeder Benutzername wird akzeptiert), die Bridge ist nur für das Heimnetz gedacht.
- Konfiguration über `GET/PUT /api/v1/alexa` (Zustand mit `listening`, `port`, `bridgeId`; PUT validiert und vergibt IDs).

### Routinen
- Pro Routine: Name, aktiv/inaktiv, Cooldown, Auslöser (ODER-verknüpft), Bedingungen (UND-verknüpft) und Aktionen (nacheinander).
- **Varianten:** Eine Routine kann mehrere Varianten mit je eigenen Auslösern und Bedingungen haben (z. B. „um 5 Uhr, falls Licht an“ oder „beim Fensteröffnen, falls Licht aus“). Alle starten dieselben Aktionen. Ein Auslöser prüft nur die Bedingungen seiner Variante.
- Ein erneuter Auslöser startet eine laufende Routine nur neu, wenn seine Bedingungen erfüllt sind und kein Cooldown läuft.
- **Auslöser:**
  - Uhrzeit (Eingabe über den Schnell-Zeitpicker, auch bei „Zeitfenster“), Sonnenauf- oder -untergang mit Versatz, Intervall;
  - Bewegung, keine Bewegung seit X Minuten;
  - Helligkeit über/unter einem Wert, Temperatur über/unter einem Wert (Hue-Sensor oder Ventil);
  - Taster-Ereignis, Licht- oder Gruppenzustand an/aus;
  - Tür/Fenster geöffnet oder geschlossen (sofort oder seit X Minuten), Luftfeuchtigkeit über/unter einem Wert, Sensorhelligkeit dunkel/dämmrig/hell.
- Funksensoren zählen außerdem als Bewegungsmelder, Taster (nur kurzer Druck) und Temperaturquelle.
- **Bedingungen:** Zeitfenster, Wochentage, Tageslicht/Dunkelheit, Helligkeit, Licht- oder Gruppenzustand, Bewegungszustand, Temperatur, Tür-/Fensterzustand, Luftfeuchtigkeit, Sensorhelligkeit.
- **Boolesche Logik mit Klammern:** Bedingungen bilden einen Ausdruck mit UND, ODER, NICHT und Klammern, z. B. „((7–12 Uhr UND Temperatur < 24 °C) ODER Temperatur < 10 °C ODER 23–01 Uhr) UND Fenster zu“. Die oberste Ebene verknüpft wahlweise mit UND, ODER oder NICHT; jede Klammer hat eine eigene Verknüpfung: alle (UND), mindestens eine (ODER) oder keine (NICHT (… ODER …)). Klammern lassen sich bis zu 4 Ebenen tief verschachteln, insgesamt höchstens 64 Einträge je oberster Bedingung; leere Klammern sind ungültig. Zeitfenster dürfen über Mitternacht gehen (23–01 Uhr). Unbekannte Sensorwerte zählen dreiwertig: Sie entscheiden nur, wenn kein anderer Wert das Ergebnis schon festlegt (dann „unbekannt“, Routine startet nicht). Klammern gelten auch für Heizsperren, auch bei der Offline-Prüfung am Handy.
- **Aktionen:**
  - Licht oder Gruppe schalten (alle Lichtbefehle), Szene abrufen;
  - Ventil-Solltemperatur, Boost starten oder stoppen, feste Ventilöffnung, Heizstufe 0–5, Rückkehr zur Temperaturregelung, Kindersicherung an/aus (auch im Routinen-Editor der App);
  - Bewegungsmelder an/aus;
  - Verzögerung.
- Hue- und Ventil-Ereignisse lassen sich frei kombinieren.
- Die Validierung prüft z. B. leeren Namen, fehlende Auslöser oder Aktionen, unbekannte Geräte und ungültige Werte. Sie ist auch einzeln über die API aufrufbar.
- Routinen lassen sich manuell ausführen. Jeder Lauf und jeder Fehler wird als Ereignis protokolliert und ins Server-Log geschrieben.

### Variablen
- Benannte Zahlen (z. B. „temp“ = 24), gespeichert auf dem Server: Name (bis 40 Zeichen, eindeutig ohne Groß-/Kleinschreibung), Wert (bis ±1 000 000), höchstens 100 Variablen.
- Jedes Zahlenfeld einer Routine oder Heizsperre lässt sich an eine Variable binden: Sonnen-Versatz, Intervall, Minuten (keine Bewegung, Fenster offen), Lux, Temperatur, Luftfeuchtigkeit, Helligkeit und Farbtemperatur im Lichtbefehl, Szenen-Helligkeit, Solltemperatur, Boost-Dauer (in Minuten), Ventilöffnung, Verzögerung, Cooldown sowie Sperr- und Freigabe-Verzögerung einer Heizsperre. Ganzzahlige Felder runden den Wert.
- Der Server übernimmt den aktuellen Wert beim Speichern in die Routine bzw. Sperre und bei jeder Änderung einer Variablen in alle Stellen, die sie verwenden; Auswertung, Offline-Prüfung am Handy und ältere App-Versionen sehen so immer die gültige Zahl.
- Eine Änderung wird abgelehnt, wenn der neue Wert eine Routine oder Sperre ungültig macht (z. B. 45 °C als Solltemperatur). Eine gelöschte Variable löst sich auf: die Felder behalten ihren letzten Wert. Routinen oder Sperren mit unbekannter Variable lassen sich nicht speichern.

### Ereignisse
- Protokoll aller Ereignisse aus Hue, Ventil, Funksensoren, Routinen, Heizsperren und Server. Abfrage seitenweise mit Quellenfilter.
- Live-Stream per Server-Sent Events.
- Automatisches Aufräumen nach der eingestellten Aufbewahrungsdauer.

### Verlauf (Licht und Ventilöffnung)
- **Licht:** Der Server zeichnet jede Änderung des Lichtzustands (aus oder Helligkeit 1–100 %) pro Lampe dauerhaft auf, sobald die Bridge sie meldet (Event-Stream und regelmäßiger Komplettabgleich). Nicht erreichbare Lampen zählen als aus, von der Bridge entfernte Lampen werden als aus vermerkt. Gespeichert werden nur Änderungen.
- **Ventile:** Jeder gelesene Ventilstatus (Abfrage und Befehl) wird mit Ventilöffnung, Ist- und Solltemperatur protokolliert, aber nur bei Änderung von Öffnung oder Solltemperatur und sonst mindestens alle 5 Minuten (Temperaturprotokoll). So lässt sich auf die Minute sehen, wann das Ventil auf wie viel Prozent gestellt wurde.
- **Akkusparende Abfrage der Ventile:** Ändert sich Öffnung, Solltemperatur, Betriebsart oder Heizstufe, liest der Server das Ventil im Minutentakt und wird bei Ruhe schrittweise langsamer (1, 1, 2, 3 Minuten, danach das eingestellte Ruheintervall, höchstens 5 Minuten, Standard 5). Nach einem Heizbefehl wird das Ventil nach etwa 30 Sekunden erneut gelesen. Fehlgeschlagene Abfragen wiederholt der Server erst im Ruheintervall.
- **Temperaturprotokoll:** Ventil- und Klimasensor-Temperaturen werden mindestens alle 5 Minuten gespeichert (bei Sensoren, solange sie senden).
- Auswertung serverseitig (`GET /history/lights`, `GET /history/valves` mit `from`, `to` in Epoch-Millisekunden und `resolution` `hour`/`day`, Standard: letzte 24 Std. stündlich): je Lampe Leuchtdauer, Anzahl Einschaltvorgänge und Leuchtdauer pro Stunde bzw. Tag; je Ventil zeitgewichtete mittlere und maximale Öffnung, Anzahl Messwerte und mittlere Öffnung pro Stunde bzw. Tag. Ein Ventilwert gilt bis zum nächsten Messwert, höchstens aber zwei Abfrageintervalle (mind. 30 Minuten); danach gilt die Zeit als Lücke. Der Server schreibt alle 5 Minuten ein Lebenszeichen; nach einem Neustart zählt die Zeit seit dem letzten Lebenszeichen weder als Leuchtdauer noch als neuer Einschaltvorgang. Eine offene Tür zählt ohne neue Meldung höchstens 60 Minuten. Stunden und Tage richten sich nach der Zeitzone des Servers.
- Zeitraum höchstens 400 Tage und höchstens 1000 Balken; Aufbewahrung 400 Tage (der letzte Lichtzustand je Lampe bleibt immer erhalten).

### REST-API
- Versioniert unter `/api/v1`, Bearer-Token-Authentifizierung. Nur `/health` ist öffentlich.
- Einheitliches Fehlerformat (`code`, `message`, `details`).
- Endpunkte für Status, Einstellungen, Bridge, Hue-Ressourcen, Ventile, Funksensoren, Heizsperren, Alexa-Bridge, Variablen, Routinen, Ereignisse und Verlauf (Liste im `README.md`).

## Android-App „HomeDeck“

Die App ersetzt Lightdeck/HomeDeck und wird als Update darüber installiert (Application-ID `com.wafflehq.lightdeck`, gleicher Signaturschlüssel nötig). Presets, Statistik, Bridge-Kopplung, gekoppeltes Thermostat und Einstellungen bleiben erhalten.

### Verbindungsarten (Peer-to-Peer oder Server)

- **Automatisch** (Standard): Direkt hat Vorrang (Hue Bridge im WLAN, am Handy gekoppeltes Thermostat per Bluetooth). Schlägt eine Anfrage wegen der Verbindung fehl (Bridge nicht erreichbar, Bluetooth aus, Thermostat außer Reichweite …), nimmt die App sofort den Server und versucht den direkten Weg erst nach 60 Sekunden wieder. Fachliche Fehler (ungültige Werte) werden nicht umgeleitet. Nur am Server gekoppelte Thermostate laufen über den Server.
- **Nur Server:** alles über den Raspberry Pi; direkte Kopplungen werden nicht genutzt.
- **Nur direkt:** wie das frühere Lightdeck, ohne Server. Routinen, Ereignisse und Server-Einstellungen brauchen den Server.
- Beide Wege liefern dieselben Daten und Befehle (gemeinsames Modul `core`), deshalb verhalten sich Startseite, Gruppen, Widgets, Statistik und Benachrichtigungen in jeder Verbindungsart gleich.

### Dashboard auf der Startseite

- Oben auf der Startseite: je Klimasensor eine Karte mit Ringanzeige für Temperatur und Luftfeuchtigkeit (ohne Sensor die effektive Temperatur des Thermostats), darunter eine Lichtkarte (Schalter für alle Lichter, je Raum ein antippbarer Chip) und die Heizventil-Stellung in Prozent mit Zieltemperatur.
- Temperaturfarbe: 19–22 °C grün („Angenehm“), darunter dunkelblau („Kühl“) und ab unter 16 °C hellblau („Kalt“), darüber gelb („Warm“) und ab 25 °C rot („Heiß“), mit fließenden Übergängen.
- Fensterkarte „Fenster und Türen“: je Tür-/Fenstersensor eine Zeile mit offen/geschlossen (ohne aktuelles Signal „–“, offen in Warnfarbe). Erscheint nur, wenn Sensoren eingetragen sind.
- Anpassen: Der Regler-Button oben auf der Startseite öffnet einen Dialog. Dort lassen sich die Karten (Temperatur und Feuchte, Fenster und Türen, Lichter, Heizventil) per Pfeil nach oben/unten umsortieren und per Schalter ein- oder ausblenden. Unter jeder Karte lässt sich jedes einzelne Element per Häkchen ein- oder ausblenden (jeder Klimasensor, jeder Tür-/Fenstersensor, „Alle“ und jeder Lichtraum); eine Karte ohne sichtbare Elemente verschwindet. Die Einstellung wird nur auf dem Handy gespeichert und gilt auch für das Dashboard-Widget (Klimasensor, Ventil, „Alle“-Schalter und Räume); Fenster und Türen zeigt das Widget nicht.
- Aktualisiert alle 30 Sekunden; Tippen auf die Klimakarte öffnet den Verlauf, auf die Ventil-Kachel die Heizung. Klima- und Fenstersensoren brauchen den Server.

### Interaktive Diagramme

- Alle Verlaufsdiagramme (Verlauf und Statistik) reagieren auf Antippen und Wischen und zeigen Zeitpunkt und Wert.
- Temperatur und Luftfeuchtigkeit werden als Liniendiagramme dargestellt (Temperatur in der Temperaturfarbe, Lücken ohne Messwert bleiben offen).

### Sensoren am Handy

- Beim Verbinden mit dem Server übernimmt die App die eingetragenen Tür- und Klimasensoren (Adresse, Name, Art) auf das Handy.
- Auf der Sensorseite empfängt das Handy ihre Funkwerte selbst per Bluetooth (Automatisch und Nur direkt). Ist der Server nicht erreichbar, erscheint ein Hinweis und die übernommenen Sensoren bleiben nutzbar. Suchen, Hinzufügen, Umbenennen, Entfernen, Verlauf und Routinen brauchen den Server.
- **Uhr stellen** (Shelly BLU H&T Display): Das Handy koppelt das Thermometer (Setup-Modus) und schreibt Zeit und Zeitzone. Nach der Umstellung auf Sommer-/Winterzeit erneut stellen.

### Bridge verbinden (Einrichtung)

- Erreichbar über den Hinweis „Bridge verbinden“ auf leeren Seiten oder über Einstellungen → Hue Bridge.
- „Bridge suchen“ fragt den offiziellen Discovery-Dienst `https://discovery.meethue.com/` ab und listet gefundene Bridges; bei genau einem Treffer wird die Adresse vorausgefüllt (eine bereits eingegebene Adresse bleibt erhalten).
- Manuelle Eingabe von IPv4-Adresse, Hostname oder IPv6-Adresse; `https://`, eckige Klammern und abschließender Schrägstrich werden entfernt, ungültige Eingaben markiert.
- „Weiter“ prüft die Bridge (Name, Bridge-ID) über `/api/config` und merkt sich den Zertifikats-Fingerabdruck.
- Kopplung per Link-Taste: Nach „Koppeln“ versucht die App 30 Sekunden lang einmal pro Sekunde einen App-Schlüssel anzufordern (Fortschrittsbalken und Restsekunden, abbrechbar). Ohne Tastendruck erscheint ein Hinweis.
- Alternativ kann ein vorhandener App-Schlüssel eingegeben werden; er wird vor dem Speichern gegen die Bridge geprüft.
- „Andere Bridge“ führt zurück zur Adresseingabe. Fehler (nicht erreichbar, ungültige Antwort, Schlüssel abgelehnt …) werden als Banner angezeigt.

### Startseite „Zuhause“

- Zwei Abschnitte: oben „Licht“, darunter „Heizung“. Der Heizungs-Abschnitt erscheint immer, auch wenn die Hue Bridge nicht eingerichtet oder nicht erreichbar ist.
- Heizung ohne Thermostat: Hinweis mit „Thermostat verbinden“ (führt zur Seite „Heizung“).
- Heizung mit Thermostat: Betriebsart, Solltemperatur bzw. Heizstufe, Raumtemperatur, Ventil, Batterie, „Kälter“/„Wärmer“, Heizstufen, Boost, Warnungen und Fehler-Banner wie auf der Seite „Heizung“, dazu „Heizung aktualisieren“ und „Details öffnen“. Beim Öffnen der Startseite wird der Status gelesen.
- Reihenfolge im Licht-Abschnitt: Zimmerdecke, Schreibtischlampe, Karte „Alle Lampen“, danach alle weiteren Räume und Zonen alphabetisch. Erkannt werden die Gruppen am Namen (Zimmerdecke/Ceiling, Schreibtisch/Desk).
- Alle Karten sind standardmäßig zugeklappt, sodass alles auf einer Seite sichtbar ist. Pro Karte auf einen Blick: Glühbirnen-Symbol (gefüllt und farbig = an, Umriss und grau = aus), Name, Anzahl eingeschalteter Lampen und Helligkeit bzw. „Aus“ sowie ein großer Schalter zum Ein-/Ausschalten. Tippen auf die Kartenzeile klappt die Details auf oder zu.
- Aufgeklappt: Helligkeitsregler (1–100 %), Kacheln der eigenen Voreinstellungen (Farbvorschau, Helligkeit, Farbtemperatur bzw. Farbe), Kacheln der Bridge-Szenen (aktive hervorgehoben) und die Schaltfläche „Details öffnen“ zur Gruppen-Detailseite.
- Karte „Alle Lampen“: Schalter schaltet alles aus, sobald irgendeine Lampe an ist, sonst alles an; aufgeklappt die großen Schaltflächen „Alle an“ / „Alle aus“ und Statuszeile. Geschaltet wird über die Bridge-Gruppe „alle Lampen“, sonst Raum für Raum.
- Aktualisieren-Schaltfläche (Licht) in der Titelleiste; Hinweis-Banner, wenn die Bridge gerade nicht erreichbar ist (zuletzt bekannte Zustände bleiben sichtbar).

### Lichter

- Alle Lichter und Gruppen mit Schalter; Detaildialog mit allen Fähigkeiten des Geräts: Helligkeit, Farbtemperatur, Farbe (Farbton), Farbverlauf, Effekt, Dynamik, zeitgesteuerter Effekt, Alert, Signal, Einschaltverhalten. Szenen abrufen.

### Gruppen-Detailseite

- Große Ein/Aus-Schaltfläche, Helligkeitsregler und Farbauswahl für die ganze Gruppe.
- Farbauswahl (abhängig von den Fähigkeiten der Lampen):
  - Weißtöne: sechs Kacheln (2200 K bis 6500 K, auf den Bereich der Lampen begrenzt) und ein stufenloser Farbtemperatur-Regler in Kelvin.
  - Farben: zwölf Farbkacheln rund um den Farbkreis.
- Voreinstellungen: Tippen wendet an, langes Drücken öffnet den Editor. „Neue Voreinstellung“ startet leer, „Aktuelle speichern“ übernimmt Helligkeit und Farbe der Gruppe.
- Szenen der Gruppe als Kacheln (Abruf über die Bridge, danach automatische Aktualisierung).
- Einzelne Lampen der Gruppe als Karten mit Ein/Aus-Schaltfläche und eigenem Helligkeitsregler (nur dimmbare Lampen). Lampen mit Farbe, Farbtemperatur oder Effekten haben eine Palette-Schaltfläche, die einen Dialog mit Farbauswahl und Effekten (z. B. Kerze, Feuer, Prisma; nur von der Lampe unterstützte) öffnet.
- Existiert die Gruppe nicht mehr auf der Bridge, erscheint ein Hinweis.

### Voreinstellungen (Presets)

- Pro Raum/Zone frei definierbar: Name (Pflicht, max. 40 Zeichen), Helligkeit (1–100 %) und Farbe.
- Farbmodus: „Nur Helligkeit“ (Farbe bleibt unverändert), „Weiß“ (Farbtemperatur) oder „Farbe“; angeboten wird nur, was die Lampen der Gruppe können.
- Reihenfolge per Pfeil-Schaltflächen ändern, Löschen mit Bestätigung.
- Beim ersten Kontakt mit einer Gruppe werden einmalig vier Standard-Voreinstellungen angelegt, angelehnt an die Belegung der Hue-Schalter: „Hell“ (100 %, ca. 3500 K), „Warm“ (100 %, ca. 2150 K), „Abend“ (80 %, ca. 2700 K) und „Gedimmt“ (10 %, ca. 2700 K). Gelöschte Standards kommen nicht zurück.
- Voreinstellungen werden lokal (Room) gespeichert und bleiben beim Trennen der Bridge erhalten.

### Steuerung und Synchronisation

- Alle Bedienungen wirken sofort in der Oberfläche (optimistische Aktualisierung) und werden gedrosselt an die Bridge gesendet (Gruppen max. alle 400 ms, Lampen alle 150 ms, nur der jeweils neueste Wert).
- Während die App sichtbar ist, werden die Zustände regelmäßig von der Bridge geladen (Intervall einstellbar); direkt nach einer Bedienung wird 1,5 Sekunden lang nicht überschrieben.
- Fehler beim Senden erscheinen als Hinweis (Snackbar).

### Heizung (Shelly BLU TRV)

- **Betriebsarten**, immer als Kennzeichen auf der Karte sichtbar:
  - *Temperatur-Modus:* Das Thermostat regelt auf die Solltemperatur.
  - *Heizstufen-Modus* (Mindestöffnung über 0 % oder Solltemperatur 4 °C = Stufe 0): Statt der Solltemperatur wird nur die Heizstufe angezeigt, abgeleitet aus der Mindestöffnung (nächstliegende Stufe).
  - *Manueller Modus* (Temperaturregelung abgeschaltet, z. B. durch eine Routine): zeigt die feste Ventilöffnung.
  - Ein laufender Boost wird zusätzlich gekennzeichnet.
- **Heizstufen:** Unter „Kälter“/„Wärmer“ liegen die Tasten 0–5 (Mindestöffnung 0 / 15 / 25 / 35 / 50 / 99 %, Solltemperatur 4 °C). „Wärmer“ führt aus Heizstufen- oder manuellem Modus zurück zur zuletzt genutzten Solltemperatur (ohne bekannte: 20 °C), „Kälter“ zum Frostschutz 4 °C; erst weitere Tipper ändern sie. Im Widget gilt dasselbe für „+“ und „−“.
- Nach dem Setzen einer Heizstufe wird der Ventilstatus nach 3, 7, 15 und 30 Sekunden Abstand nachgelesen, bis das Ventil die Stufe erreicht hat. Ebenso beim Zurückwechseln in den Temperatur-Modus per „Kälter“/„Wärmer“, bis sich die Ventilstellung ändert.
- **Batteriestand** gut sichtbar als farbiges Kennzeichen oben auf der Karte (ab 20 % rot, unbekannt als „–“), außerdem im Widget und für Server-Thermostate in den Auswahl-Chips. Der letzte Stand wird gemerkt.
- **Widget:** zeigt Betriebsart, Solltemperatur bzw. Stufe und Batteriestand.

- Eigene Seite „Heizung“ im Seitenmenü (zusätzlich zum Abschnitt auf der Startseite) für Kopplung, Details, Umbenennen und Entfernen. Thermostate werden je nach Verbindungsart über den Server oder direkt per Bluetooth LE gesteuert (ohne Cloud). Direkt am Handy kann ein Thermostat gekoppelt sein, am Server beliebig viele; bei mehreren erscheint oben eine Auswahl (Chips), die gewählte gilt auch für Startseite und Widget. Unter den Werten steht, worüber das Thermostat gesteuert wird (Server, Bluetooth oder Server mit Bluetooth als Ausweichweg).
- **Zusätzlich am Handy koppeln:** Bei einem am Server gekoppelten Thermostat (Verbindungsart Automatisch) bietet die Seite „Auch mit diesem Handy koppeln“ an: Anleitung, Bluetooth-Berechtigung, Suche (30 s), Android-Kopplung, Statusprüfung. Am Handy ist weiterhin nur ein Thermostat möglich.
- **Uhr stellen:** Button auf der Seite „Heizung“, über den Server oder direkt per Bluetooth (dann mit der Zeit des Handys).
- **Raumfühler:** Auswahl auf der Seite „Heizung“ für Server-Thermostate; ist noch kein Thermometer hinzugefügt, steht dort ein Hinweis.
- **Zwei Temperaturen:** „Effektive Temperatur“ (verknüpfter Raumfühler, ohne Verknüpfung oder ohne aktuellen Wert der Fühler des Ventils) und „Temperatur am Ventil“. Das Widget zeigt als „Raum“ die effektive Temperatur. Der Server liefert den Wert des Raumfühlers als `externalCelsius` mit dem Ventil.
- Koppeln: Anleitung auf der Seite (Drehknopf 4× in 10 Sekunden hin und her, Bluetooth-Pairing wählen, bis „bLe“ blinkt). „Thermostat suchen“ fragt die Berechtigungen an und sucht 30 Sekunden (abbrechbar, auch per Zurück). Gelistet werden Shelly-Geräte mit Adresse und Signalstärke (nur die Adresse, wenn keine Stärke bekannt ist), erkannte Thermostate zuerst. „Koppeln“ stößt die Android-Bluetooth-Kopplung an, liest zur Prüfung den Status und speichert das Gerät erst bei Erfolg. Ist der Server verbunden (Automatisch oder Nur Server), sucht und koppelt stattdessen der Raspberry Pi (keine Handy-Berechtigung nötig); ist er nicht erreichbar, sucht im Modus Automatisch das Handy. Weitere Thermostate kommen über „Ventil hinzufügen“ dazu.
- Anzeige: Solltemperatur (groß), Raumtemperatur, Ventilöffnung, Batteriestand (vom Server bzw. aus den BTHome-Funkmeldungen, solange die Seite offen ist) und Warnungen (nicht kalibriert, nicht montiert, Batterie schwach, externe Temperatur fehlt).
- Bedienung: „Kälter“/„Wärmer“ in 0,5-°C-Schritten (4–30 °C); mehrere Tipps werden nach 0,9 Sekunden als ein Befehl gesendet, bei Fehlern gilt wieder der letzte bekannte Wert. Boost für 30 Minuten starten und beenden.
- Der Status wird beim Öffnen der Seite, über „Aktualisieren“ und nach jedem Befehl gelesen; jeder Zugriff baut eine kurze eigene Verbindung auf (ein zweiter Versuch, falls das Thermostat nicht erreichbar ist oder die Verbindung mitten im Befehl abbricht; die Ventil-Kalibrierung wird nur wiederholt, wenn schon der Verbindungsaufbau scheitert). „Aktualisieren“ startet auch die Batterie-Überwachung neu, wenn sie z. B. wegen ausgeschaltetem Bluetooth abgebrochen ist; beim Verlassen der Seite endet eine laufende Suche. Im Hintergrund wird nur für das Heizungs-Widget zugegriffen.
- „Temperatur korrigieren“ (nur auf der Seite „Heizung“): Das Thermostat sitzt am Heizkörper und misst dort oft zu warm. Der Dialog liest Messwert und gespeicherte Korrektur aus dem Thermostat. Man gibt ein, was ein Raumthermometer zeigt (Komma oder Punkt); die App berechnet daraus die neue Korrektur (bisherige Korrektur + Raumthermometer − Messwert, auf 0,1 °C gerundet, höchstens ±12,5 °C, sonst Hinweis und „Übernehmen“ gesperrt) und speichert sie dauerhaft im Thermostat. „Korrektur zurücksetzen“ setzt sie auf 0. Eine aktive Korrektur steht unter der Raumtemperatur („Korrektur: −3,8 °C“), sobald sie in dieser Sitzung gelesen wurde. Das Thermostat übernimmt sie bei seiner nächsten Messung.
- „Ventil kalibrieren“ (nur auf der Seite „Heizung“, über Server oder direkt): Nach einer Bestätigung (Hinweis auf Motorgeräusch, Dauer und montiertes Thermostat mit geschlossenem Deckel) stößt die App die Motor-Kalibrierung neu an und liest danach den Status. Ein Banner meldet „Kalibrierung ausgeführt“; bleibt die Warnung „nicht kalibriert“, soll man die Montage prüfen. Beim Wechsel oder Entfernen des Thermostats verschwindet das Banner.
- „Umbenennen“ ändert den Namen (am Server und/oder in der App). „Thermostat entfernen“ (mit Bestätigung) entfernt es vom Server und vergisst es in der App; die Android-Kopplung wird in den Systemeinstellungen entfernt.
- Fehler (Bluetooth fehlt oder aus, Berechtigung fehlt, Kopplung fehlgeschlagen, nicht gekoppelt, nicht erreichbar, unerwartete Antwort, Befehl abgelehnt) erscheinen als Banner mit technischem Detail.
- Berechtigungen: Android 12+ „Geräte in der Nähe“; bis Android 11 Standort (nur für die Bluetooth-Suche, Standort muss eingeschaltet sein).
- Protokoll: JSON-RPC über GATT (`TRV.GetStatus`, `TRV.SetTarget`, `TRV.SetBoost`, `TRV.ClearBoost`, `TRV.Calibrate`, `Temperature.GetConfig`/`Temperature.SetConfig` mit `offset_C`), UUIDs und Ablauf nach Shelly-BLE-Doku (https://shelly-api-docs.shelly.cloud/docs-ble/Devices/BLU_ZB/trv/) und Mongoose OS rpc-gatts (https://github.com/mongoose-os-libs/rpc-gatts).

- **Gesperrte Heizung:** Banner mit dem Namen der Sperre; „Wärmer“, Heizstufen 1–5 und Boost sind deaktiviert.
- **Sperre ohne Serverweg:** Auch direkte Befehle (Bluetooth, Widget) prüft die App vorher, sobald ein Server eingerichtet ist. Ist er nicht erreichbar, wertet das Handy die zuletzt bekannten Sperren selbst aus (kurze Bluetooth-Suche nach den Sensoren; war eine Sperre aktiv und der Sensor schweigt, bleibt sie aktiv). Verzögerungen gelten dabei nicht, Bedingungen mit Hue-Daten kann das Handy nicht prüfen. Ohne eingerichteten Server gibt es keine Sperren.
- **Raumfühler:** Bei Server-Thermostaten wählbar zwischen eingebautem Fühler und einem Klimasensor.

### Tür- & Klimasensoren

- Eigene Seite im Seitenmenü (braucht den Server): Sensoren suchen, hinzufügen, umbenennen, entfernen; Werte, Batterie, letztes Signal und Warnungen; Aktualisierung alle 10 Sekunden.

### Heizsperren

- Eigene Seite im Seitenmenü (braucht den Server): Liste mit Beschreibung und Kennzeichen „aktiv“, ein-/ausschalten, anlegen, bearbeiten, löschen. Der Editor bietet alle Einstellungen der Sperre; eine neue Sperre ist mit dem ersten Türsensor „offen“ vorbelegt. Verzögerungen und Zahlen in Bedingungen lassen sich wie bei Routinen an Variablen binden.

### Alexa

- Eigene Seite im Seitenmenü (braucht den Server): Alexa-Bridge ein-/ausschalten mit Statushinweis (läuft / läuft nicht auf Port), Liste der virtuellen Lampen mit ihren belegten Befehlen, anlegen, bearbeiten, löschen (mit Bestätigung).
- „Alle Lampen, Räume und Heizungen hinzufügen“ legt für jede noch nicht zugeordnete Lampe, jeden Raum/jede Zone (ohne „Zuhause“) und jede Heizung ein Gerät mit Standardzuordnung an (Lampen/Räume: an, aus, Helligkeit durchgereicht, Farbe und Farbtemperatur, wenn die Lampe bzw. mindestens eine Lampe des Raums sie kann; Lampen ohne Dimmfunktion ohne Helligkeit; Heizung: An 23 °C, Aus 4 °C, Helligkeit = minimale Öffnung). Doppelte Namen bekommen ein Suffix; es zeigt, wie viele Geräte hinzukamen.
- Editor je Gerät: Name und je Befehl (Einschalten, Ausschalten, Helligkeit, Farbe, Farbtemperatur) eine Liste von Aktionen; ein Dialog wählt Typ, Ziel (Lampe, Raum/Zone, Szene, Heizung) und Wert (Temperatur, Öffnung in Prozent oder „Helligkeit von Alexa“). Der Editor prüft vor dem Speichern wie der Server.

### Dashboard-Widget

- Homescreen-Widget „Dashboard“ (4×2): Temperatur (Thermometer-Symbol in der Temperaturfarbe, mit Einordnung), Luftfeuchtigkeit, Ventilöffnung und darunter Lichtschalter „Alle“ plus bis zu drei Räume. Tippen auf die Werte öffnet die App. Schlägt eine Aktualisierung fehl (kein Netz, Server oder Bridge kurz nicht erreichbar), behält das Widget die zuletzt bekannten Lichter und Messwerte; „Lichter nicht erreichbar“ erscheint nur, solange noch nie Lichter geladen wurden oder keine Bridge eingerichtet ist.
- Aktualisierung im Minutentakt wie die Licht-Widgets; Temperatur und Feuchte kommen vom Server. Nicht bestätigte Werte werden als „–“ gezeigt, ohne erreichbare Bridge entfallen die Schalter.

### Heizstufen-Widget

- Homescreen-Widget „Heizstufe“ (1×1): Symbol und Farbe zeigen den Status (Flamme = heizt, Schneeflocke = Stufe 0, Thermometer = keine Wärme nötig, Schloss = gesperrt, Warnsymbol = Fehler; hervorgehoben während des Sendens), darunter Stufe bzw. Solltemperatur.
- Tippen öffnet ein Popup über dem Homescreen mit den Stufen 0–5, „Aktualisieren“ und „Schließen“; bei Heizsperre ist nur Stufe 0 wählbar. Ohne Thermostat öffnet Tippen die App.

### Heizungs-Widget

- Homescreen-Widget „Heizung“ (4×2, in der Größe änderbar): Solltemperatur (groß), Raumtemperatur mit Uhrzeit des letzten Abrufs und die Schaltflächen „−“ (0,5 °C kälter), „Boost“ (30 Minuten starten bzw. „Boost aus“) und „+“ (wärmer). Bei aktivem Boost ist die Fläche in der Tertiärfarbe hervorgehoben.
- Tipps werden sofort angezeigt („Wird gesendet…“); mehrere Temperatur-Tipps werden 1,5 Sekunden gesammelt und als ein Befehl gesendet, Boost sofort. Gesendet wird per WorkManager.
- Kein unbestätigter Zustand: Nach einem fehlgeschlagenen Zugriff (aus App oder Widget) verschwinden Werte und Schaltflächen; stattdessen „Nicht erreichbar“, „Bluetooth ist aus“, „Thermostat-Fehler“ (Tippen fragt neu ab) bzw. „Tippen, um die App zu öffnen“ (Berechtigung oder Kopplung fehlt). Ohne verbundenes Thermostat „Nicht eingerichtet“ (Tippen öffnet die App).
- Bei aktiver Heizsperre zeigt das Widget „Heizung gesperrt“; „+“ ist ohne Wirkung.
- Tippen auf den oberen Bereich fragt den Status neu ab. Solange das Widget liegt, wird zusätzlich alle 15 Minuten gelesen (schont die Thermostat-Batterie). Jeder Zugriff aus der App aktualisiert das Widget ebenfalls.

### Licht-Widgets

- Zwei Homescreen-Widgets (2×1, in der Größe änderbar): „Zimmerdecke“ und „Schreibtischlampe“. Ein Tipp schaltet die Gruppe ein oder aus (wie der Ein/Aus-Schalter am Smart Dimmer) – ohne die App zu öffnen.
- Der Zustand ist auf den ersten Blick erkennbar: an = auffällige Akzentfläche (Tertiärfarbe) mit dickem Rahmen in der Primärfarbe, größerer gefüllter Glühbirne und größerem „An“; aus = graue Fläche, Umriss-Glühbirne und großes „Aus“.
- Aktualisierung: Solange mindestens ein Widget auf dem Homescreen liegt, holt ein Hintergrundlauf (WorkManager, sich selbst neu einplanende Einzelaufträge) jede Minute den Zustand von der Bridge. Beim Einschalten des Bildschirms und bei Netzwerkänderungen (neues Standardnetz, z. B. Wechsel zwischen WLAN und Mobilfunk, oder Verlust des Netzes) wird sofort aktualisiert (beides, solange der App-Prozess lebt; sonst greift der Minutentakt), nach erfolgreichem Umschalten nach 3 Sekunden zur Bestätigung. Zusätzlich aktualisieren App-Abrufe und der 15-Minuten-Statistiklauf die Widgets. Im Doze-Modus (Bildschirm lange aus) verschiebt Android die Läufe; sie holen nach, sobald das Gerät wieder aktiv ist. Ist beim Hinzufügen noch nichts bekannt, wird der Zustand einmalig live geholt (bis 4 Sekunden); gelingt das nicht, steht „Tippen zum Schalten“ da.
- Kein unbestätigter Zustand: Ein Widget zeigt „An“/„Aus“ nur, solange der letzte Abruf erfolgreich war. Schlägt ein Abruf fehl (App, Hintergrundlauf oder Tippen), zeigen beide Widgets statt des letzten bekannten Zustands „Keine Verbindung“ (Bridge nicht erreichbar, Offline-Symbol) bzw. „Bridge-Fehler“ (z. B. Schlüssel abgelehnt, Zertifikat geändert; Fehlersymbol), jeweils in Fehlercontainer-Farben. Ohne verbundene Bridge steht „Nicht eingerichtet“ da. Mit dem nächsten erfolgreichen Abruf kehrt die normale Anzeige zurück.
- Tippen ohne Verbindung: Zeigt ein Widget „Keine Verbindung“ oder „Bridge-Fehler“, schaltet ein Tipp nicht um, sondern fragt nur den Zustand neu ab – ohne Cooldown. Gelingt der Abruf, erscheint wieder „An“/„Aus“, und erst der nächste Tipp schaltet.
- Fehlgeschlagenes Umschalten: Das Widget wird für 5 Sekunden rot (Fehlerfarbe, Fehlersymbol) und zählt „Fehlgeschlagen · 5 s … 1 s“ herunter; in dieser Zeit ist es nicht antippbar. Danach wird der Zustand sofort neu abgefragt. Das gilt auch, wenn keine Bridge verbunden ist oder die Gruppe fehlt. Bleibt ein Cooldown durch einen beendeten Prozess hängen, räumt ihn der nächste Hintergrundlauf ab.
- Doppeltes Tippen: Solange ein Umschalten pro Widget noch läuft, werden weitere Tipps auf dasselbe Widget ignoriert.
- Die Gruppen werden am Namen erkannt (Zimmerdecke/Ceiling, Schreibtisch/Desk).

### Sensoren

- Eigene Seite im Seitenmenü: eine Karte pro Sensorgerät (z. B. Bewegungsmelder) mit Bewegung (erkannt/keine/deaktiviert/unbekannt), Temperatur (°C), Helligkeit (lx) und Batteriestand.
- Große Schaltfläche zum Aktivieren/Deaktivieren des Bewegungsmelders; darunter Empfindlichkeit (Regler) sowie Temperatur- und Lichtsensor an/aus, sofern der Melder sie meldet.
- Weitere batteriebetriebene Geräte (z. B. Schalter, Dimmer) mit Batteriestand; niedrige Stände sind rot markiert.

### Statistik

- Eigene Seite im Seitenmenü mit Zeitraum 24 Std., 7 Tage oder 30 Tage.
- Überblick: Leuchtdauer gesamt und Anzahl der Einschaltvorgänge.
- Zeitverlauf: pro Lampe ein Balken über den Zeitraum; helle/dunkle Abschnitte zeigen die Helligkeit, Lücken bedeuten aus.
- „Einschaltphasen“ je Lampe (neueste zuerst, bis 30): Zeitraum von–bis, Dauer, wodurch ein- und wodurch ausgeschaltet wurde; laufende Phasen sind als „jetzt (an)“ markiert. Helligkeitsänderungen innerhalb einer Phase teilen sie nicht.
- „Wodurch das Licht eingeschaltet wurde“: Einschaltvorgänge nach Quelle – diese App, Widget, Schalter, Bewegungsmelder, Extern (Hue-App, Alexa, Automationen) und Unbekannt. Die Bridge meldet nicht, wer geschaltet hat: App und Widget sind bekannt, Schalter und Bewegungsmelder werden über ihren Aktivitäts-Zeitstempel in der Zeit seit der letzten Prüfung erkannt, alles Übrige gilt als extern (Alexa lässt sich nicht von der Hue-App unterscheiden). Die erste Beobachtung einer Lampe hat keine Quelle.
- Nutzung: bei 24 Std. Leuchtdauer nach Tageszeit (24 Balken), bei 7/30 Tagen Leuchtdauer pro Tag.
- Pro Lampe: Zeit an (mit Anteil), Zeit aus, durchschnittliche Helligkeit bei an, Anzahl Einschaltvorgänge und Helligkeitsverteilung (aus, 1–25, 26–50, 51–75, 76–100 %).
- Letzte Änderungen: die neuesten 40 Schaltvorgänge mit Zeit, Helligkeit und Quelle.
- Jedes Ein-/Ausschalten in der App wird sofort in der Reihenfolge des Tippens aufgezeichnet (auch schnelles Aus-/Einschalten zwischen zwei Aktualisierungen); Helligkeits-Regler erst bei der nächsten Aktualisierung.
- Aufgezeichnet wird bei jeder Aktualisierung, solange die App offen ist, jede Minute, solange ein Widget liegt, und zusätzlich alle 15 Minuten im Hintergrund (WorkManager, Netzwerk nötig). Es werden nur Änderungen gespeichert (lokal in Room, 400 Tage); Zeiten zwischen zwei Beobachtungen gelten als unverändert, sodass Schaltvorgänge zwischen zwei Hintergrundläufen nur ungefähr erfasst werden.

### Benachrichtigung bei externem Schalten

- Jedes Ein- oder Ausschalten einer Lampe, das nicht über die App (inkl. Widgets) ausgelöst wurde, erzeugt eine Benachrichtigung (Lampenname, Quelle: Schalter/Fernbedienung, Bewegungsmelder oder sonstige).
- Reine Helligkeits-/Farbänderungen und die erste Beobachtung einer Lampe lösen nichts aus.
- Erkennung beim Abgleich mit der Bridge: im Vordergrund per Auto-Refresh, im Hintergrund jede Minute bei platziertem Widget, sonst alle 15 Minuten (WorkManager-Minimum), daher kann sich die Meldung im Hintergrund verzögern.
- Android 13+: Berechtigung wird beim Start erfragt; Kanal „Licht geschaltet“ ist in den Systemeinstellungen abschaltbar.

### Routinen

- Liste mit lesbarer Beschreibung (Wann/Dann), aktivieren/deaktivieren, löschen.
- „Testen“ führt eine Routine sofort aus (ohne Bedingungen und Cooldown) und meldet Erfolg oder Fehler; dauert der Lauf länger als etwa 5 Sekunden, bleibt es bei „gestartet“.
- Editor für alle Auslöser, Bedingungen und Aktionen, mit „Oder-Variante hinzufügen“ für weitere Varianten.
- Bedingungs-Editor als Baum (auch im Heizsperren-Editor): Formel-Vorschau mit Klammern; Auswahl der Verknüpfung der obersten Ebene (ab zwei Bedingungen); Klammern als eigene Zeilen „(“ bzw. „NICHT (“ mit Verknüpfungs-Chip (UND/ODER/NICHT) und „)“, eingerückt nach Tiefe; zwischen Geschwistern ein „UND“/„ODER“-Chip. Bedingung antippen öffnet den Bearbeiten-Dialog. Menü je Bedingung: „In Klammer setzen“, „Entfernen“; Menü je Klammer: „Bedingung hinzufügen“, „Klammer hinzufügen“, „Klammer auflösen“ (Inhalt bleibt), „Klammer mit Inhalt löschen“. Schaltflächen „Bedingung“ und „Klammer“ fügen auf oberster Ebene hinzu. Drag & Drop über den Griff (kurz gedrückt halten): Bedingungen und ganze Klammern lassen sich frei verschieben, auch in Klammern hinein oder heraus (vor „)“ ablegen = in die Klammer, danach = dahinter); eine gezogene Klammer klappt währenddessen zu einer Zeile zusammen; Verschiebungen über die erlaubte Tiefe werden ignoriert. Am Rand des sichtbaren Bereichs scrollt die Seite mit, solange die Liste dort verdeckt ist; ist sie ganz sichtbar, bleibt die Seite stehen. Die KI-Erstellung kennt Klammern; die KI-Erstellung kann ebenfalls Varianten anlegen; Reihenfolge der Aktionen änderbar; Server-Validierung mit Hinweisen.
- KI-Erstellung: Gemini erzeugt eine Routine aus einer Beschreibung in Alltagssprache.
- Routinen laufen auf dem Server und brauchen eine Server-Verbindung.
- Zahlenfelder (auch Cooldown) haben ein Symbol { } zum Einsetzen einer Variablen; ein gebundenes Feld zeigt „Name · Wert“ und lässt sich über „Feste Zahl“ wieder lösen. Die Beschreibung nennt die verwendeten Variablen.

### Variablen
- Seite „Variablen“ im Seitenmenü: Liste mit Name, Wert und Verwendung („Verwendet in: …“), Hinzufügen und Bearbeiten im Dialog (Name frei und eindeutig, Zahl im erlaubten Bereich), Löschen mit Rückfrage.
- Passt ein neuer Wert nicht zu einer Routine oder Sperre, nennt die App diese und speichert nicht.

### Ereignisse

- Chronologisches Protokoll des Servers mit Quellenfilter und Nachladen.

### Verlauf (Server)

- Eigene Seite „Verlauf“ im Seitenmenü mit den vom Server aufgezeichneten Daten (braucht eine Server-Verbindung); Zeitraum 24 Std. (stündlich), 7 Tage oder 30 Tage (täglich, ab Mitternacht).
- „Leuchtdauer je Lampe“: Balkendiagramm mit einem Balken pro Lampe (längste zuerst), Leuchtdauer, Gesamtsumme und Anzahl Einschaltvorgänge.
- „Leuchtdauer pro Stunde/Tag“: Säulendiagramm über alle Lampen.
- „Tür- & Klimasensoren“: Öffnungen und Öffnungsdauer je Türsensor, Temperatur und Feuchte (min./Ø/max.) je Klimasensor.
- „Ventilöffnung“: pro Ventil ein Säulendiagramm der mittleren Öffnung (0–100 %) pro Stunde bzw. Tag mit Ø, Maximum und Anzahl Messwerte; ohne Messwerte im Zeitraum ein Hinweis.

### Einstellungen

Die Einstellungen sind in zwei Gruppen gegliedert: „Geräte & Verbindung“ (Verbindung, Hue Bridge, Standort & Server) und „App“ (Anzeige, KI-Assistent, Über die App).

- **Verbindung:** Oben die Verbindungsart („Automatisch“ = Standard: direkt, sonst über den Server; „Nur Server“; „Nur direkt“) mit Erklärung, aktuell genutztem Weg und Aktualisierungsintervall (2, 5, 10 oder 30 Sekunden, Standard 5). Darunter der Home-Server: URL und API-Token; die Verbindung wird vor dem Speichern geprüft, das Token verschlüsselt gespeichert (Android Keystore, AES-GCM). Trennen ist möglich.
- **Hue Bridge:** Umschalter „Dieses Handy“ / „Server“.
  - Dieses Handy: Name, Adresse, Bridge-ID, Verbindungsstatus, Zertifikatsstatus und ggf. Fehlermeldung. „Neu verbinden“ öffnet die Einrichtung; „Bridge trennen“ (mit Bestätigung) löscht den App-Schlüssel vom Gerät.
  - Server: Suche, Koppeln, App-Key übernehmen, Trennen – für die Bridge-Verbindung des Raspberry Pi.
- **Standort & Server:** Standort (Sonnenzeiten), Abfrageintervall der Ventile, Aufbewahrung der Ereignisse.
- **Anzeige:** Design (System/Hell/Dunkel), Farben (Farbthemen des WaffleHQ-Designsystems) und obere Navigationsleiste aus der Lib (einklappbar, Halbkreis-Pfeilsymbol ein/aus, Position links/Mitte/rechts, Wisch-Haltedauer).
- **KI-Assistent (Gemini):** eigener API-Schlüssel und Modell für die KI-Erstellung von Routinen.
- **Über die App:** Open-Source-Lizenzen der Bibliotheken und Schriften sowie die Build-Version (Zeitstempel des Builds, `BuildConfig.BUILD_TIME_MILLIS`, lokal formatiert; rein informativ).

### Zurück-Verlauf

- Die Zurück-Geste/-Taste macht Aktionen in umgekehrter Reihenfolge rückgängig: zuerst aufgeklappte Karten der Startseite (jeweils eine pro Druck, in Öffnungsreihenfolge), gewählter Statistik-Zeitraum (zurück auf „Tag“) und geöffnetes Seitenmenü, danach der Seitenwechsel.
- Dialoge schließen sich wie üblich zuerst. Wird eine Aktion manuell zurückgesetzt, verschwindet sie aus dem Verlauf; beim Seitenwechsel zurück werden die Aktionen der Zielseite wieder rückgängig gemacht.
- Technisch: `BackHistory` + `BackHistoryEffect`, ein zentraler `BackHandler` in `AppNavHost`.

### Sicherheit und Datenschutz

- Verbindung zur Bridge ausschließlich per HTTPS mit gepinntem Zertifikat (SHA-256 des Public Keys, „Trust on first use“); ändert sich das Zertifikat, wird eine neue Kopplung verlangt. Gilt für App und Server.
- App-Schlüssel und Server-Token werden mit AES-GCM verschlüsselt gespeichert (Schlüssel im Android Keystore); Backups sind deaktiviert.
- Die App ändert nur Lampen-, Szenen- und Bewegungsmelder-Zustände; die Konfiguration der Bridge (Räume, Szenen, Regeln) wird nicht verändert.

### Sprache und Design

- Alle Texte auf Deutsch, Englisch als Fallback (`values/`), Pluralformen für Anzahlen und Sekunden.
- WaffleHQ-Designsystem v2.1 aus dem Basis-Projekt (Hell/Dunkel, Farbthemen), Navbar-Collapse und Gemini über die Lib-Module, große Bedienelemente (Schaltflächen 64–76 dp, Kacheln ab 76 dp). Dev-Package über `-PdevPackage=true`.

## Projektspezifische Ausnahmen

- Die App spricht den Server im LAN per HTTP an (Cleartext in der Network-Security-Config erlaubt). Die Bridge wird weiterhin nur per HTTPS mit Pinning angesprochen. Empfohlen ist ein HTTPS-Reverse-Proxy, wenn der Server außerhalb des Heimnetzes erreichbar sein soll.
- Hue-Lampen werden generisch über ihre gemeldeten Fähigkeiten unterstützt; es gibt keine modellspezifische Sonderbehandlung.
- Package `com.wafflehq.lightdeck`, Datenbankdatei `lightdeck.db`, DataStore-Namen, Keystore-Alias sowie Widget- und Worker-Klassennamen behalten die Lightdeck-Namen, damit das Update die Daten übernimmt.
- Unterhalb von Android 13 sind für GATT-Lesen und -Schreiben nur die als veraltet markierten Bluetooth-APIs verfügbar; sie werden ausschließlich dort in `AndroidGattLink` genutzt.
- Die dünnen Android-Bluetooth-Adapter (`data/trv/Android*`), Widgets und Worker sind von der Coverage ausgenommen; Protokoll und Logik darüber sind getestet.
- Eigener `X509TrustManager` (`PinningTrustManager` in `core`) ist nötig, weil die Bridge ein selbst signiertes Zertifikat nutzt; er prüft den gepinnten Schlüssel strikt.
- `google-http-client` (Lint-Warnung „TrustAllX509TrustManager“) kommt transitiv über die Settings-Lib (Google-Drive-Backup) und wird von der App nicht genutzt.
- Lampen-Vorschaufarben werden aus den Bridge-Daten berechnet; Homescreen-Widgets nutzen Glance mit `GlanceTheme`-Farben (siehe `styling-exceptions.md`).
- H&T, das Stellen der Uhr (Thermostat und Thermometer) und das Mithören der Sensoren am Handy sind nicht an echten Geräten geprüft. Quellen der Protokolle: https://github.com/sblibs/pySwitchbot (MIT) und https://shelly-api-docs.shelly.cloud/docs-ble/ (Uhr: .../Devices/BLU_ZB/ht_display/ und .../Devices/BLU_ZB/trv) .
- Die gleichzeitige Bluetooth-Kopplung eines Thermostats mit Raspberry Pi und Handy ist nicht am echten Gerät geprüft.
