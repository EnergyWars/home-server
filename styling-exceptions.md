# Styling-Ausnahmen

## Custom-Elemente

| Element | Datei | Begründung |
|---|---|---|
| Große Schaltflächen (`BigActionButton`, `PowerToggleButton`) | `app/.../ui/components/ControlComponents.kt` | Basieren auf `AppButton`, aber mit Mindesthöhe 64/76 dp und größerem Icon für einfache Bedienung. |
| Farb-/Szenen-Kacheln (`ColorTile`, `TileGrid`) | `app/.../ui/components/ControlComponents.kt` | `AppCard` mit `AppColorDot`; die Library bietet keine Kachel mit Farbvorschau. |
| Homescreen-Widgets (`ToggleWidget`) | `app/.../ui/widget/ToggleWidgets.kt` | Technische Unmöglichkeit: Glance rendert RemoteViews, Compose-Library-Bausteine, `AppTheme`-Tokens, `AppSpacing`/`AppRadius` und `MaterialTheme.typography` sind dort nicht nutzbar. Farben ausschließlich aus `GlanceTheme.colors` (Rollen tertiary/primary/error/errorContainer/surfaceVariant). |
| Heizungs-Widget (`HeatingWidget`) | `app/.../ui/widget/HeatingWidget.kt` | Technische Unmöglichkeit (Glance/RemoteViews wie oben). Farben ausschließlich aus `GlanceTheme.colors` (Rollen surfaceVariant/tertiaryContainer/errorContainer/primaryContainer). |
| Widgets Dashboard und Heizstufe | `app/.../ui/widget/{DashboardWidget,HeatingStageWidget}.kt` | Technische Unmöglichkeit (Glance/RemoteViews). Farben aus `GlanceTheme.colors`, Temperaturfarbe aus `temperatureColorsFor`. |
| Ringanzeigen (`Gauge`) | `app/.../ui/home/DashboardSection.kt` | Datenvisualisierung; Material 3 kennt keine 270°-Anzeige mit Wert in der Mitte. |
| Verlaufsdiagramme (`BarChart`, `LineChart`, `TimelineBar`, `BucketBar`, `ShareBar`) | `app/.../ui/statistics/*Chart*.kt` | Datenvisualisierung mit Auswahl per Antippen/Wischen. |
| Farbauswahl (`ColorChooser`) | `app/.../ui/components/ColorChooser.kt` | Farbpunkte und Regler aus `AppColorDot`/`AppSlider`; Auswahlrahmen nutzt `primary`/`outline` aus dem Theme. |

## Abweichungen vom Basis-Projekt

| Thema | Basis-Projekt | Diese App | Grund |
|---|---|---|---|
| Vorschaufarben von Lampen, Szenen und Voreinstellungen | – | Zur Laufzeit aus Farbtemperatur (Mirek) bzw. CIE-xy-Werten berechnete `Color(r, g, b)` (`ui/components/LightColorUi.kt`, `domain/color/LightColorMath.kt`) | Zeigen den echten Lichtzustand; sind Daten, keine Theme-Farben. |
| Temperaturfarben | – | Feste Skala hellblau→rot aus den Palettenrampen (`temperatureColors` in `Theme.kt`), nicht einstellbar | Fachliche Bedeutung der Farben ist vorgegeben. |
| Showcase und Feature-Dateien | Showcase-Seiten, Einstellungsseite für `features/*.md` | Entfallen | Für die App nicht relevant. |
