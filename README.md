# aste

**aste** is a native Android GPS activity-tracking app built with **Kotlin** and **Jetpack Compose** for recording and analyzing **Walk**, **Bike**, and **Car** trips.

---

## Features

### Live Map & Recording (`Home`)
- Full-bleed **Mapbox Maps SDK** (`TextureView`) with 5 switchable layers: **Dark**, **Satellite**, **Light**, **Traffic Night**, and **Standard 3D**.
- Adaptive frosted-glass floating controls (`Haze`) that automatically switch between **dark glass + white icons** and **light glass + dark icons** (plus status bar icon polarity) based on the active map style.
- **Course-Up / North-Up** travel direction control with shortest-arc bearing smoothing and pinch-zoom preservation while following.
- Live route trail drawn on the map while recording, with **Pause / Resume / Stop** HUD and confirmation dialog.
- On-demand **foreground service & live notification** (appears **only** while actively recording a trip, showing duration, distance, speed/pace, altitude, and **Pause / Resume / Stop** actions).
- Graceful **GPS OFF → ON** recovery: prompts the system enable-location dialog when Location is off, listens to provider-toggle broadcasts, and resets the Mapbox pulsing puck automatically.

### Smart GPS & Altitude Pipeline
- **Single-owner location architecture**: `LocationTrackingService` owns GPS updates during recording; `LocationViewModel` uses lightweight idle `PRIORITY_BALANCED_POWER_ACCURACY` updates only while browsing the map.
- **Battery optimizations**: suspends GPS polling and stops the 1-second timer coroutine while **Paused**; uses distance thresholds and batching per `GpsPowerMode` (**High / Balanced / Saver**); throttles `SharedPreferences` cache writes.
- **Duplicate & outlier filtering**: monotonic timestamp/elapsed-realtime deduplication and mode-aware plausible speed/jump rejection (`Walk: 25`, `Bike: 80`, `Car: 220 km/h`).
- **Altitude quality & smoothing**: API 26+ vertical accuracy gate (`≤ 15 m`), 5-sample sliding median filter + light EMA smoothing, separate raw (`rawAltitudeMeters`) and filtered (`altitudeMeters`) columns in Room, and `3.0 m` elevation gain hysteresis.
- **Crash recovery**: persists active session ID and pause state so interrupted trips recover with accurate active (non-paused) duration.

### Trip Analytics & Replay
- Standalone full-screen analytics view with a **Green → Yellow → Orange → Red** speed-gradient route map, start/finish pins, **Top Speed** & **Peak Elevation** markers, and fullscreen toggle.
- On-demand **trip replay** with timeline scrubber (`1×–10×` speed).
- Flat dual-axis **Speed & Altitude** graph (with Time/Distance toggle, touch scrubbing, opening reveal animation, and automatic downsampling up to `260` points for smooth 60 fps on long trips).
- **Speed distribution** bar, **Moving / Total / Stopped** time breakdown, auto-detected highlights, and **GPX 1.1 export** via `FileProvider`.

### Trips History (`Trips`)
- Mode filter pills (**All / Walk / Bike / Car**) and date-grouped trip list.
- Illustrated activity banner tiles (WebP) with seamless multi-stop dark gradients and swipe-to-delete with confirmation dialog.

### Profile & Personal Records (`Profile`)
- Editable display name, editable weekly active goal (**Walk + Bike**), and active-day streak badge.
- `Week / Month / All` × `Active / All / Drive` filters.
- Featured full-width banner card for your top mode plus side-by-side cards for the remaining modes.
- Summary stats card, 7-day **Distance Trend** gradient line/area chart, 2×2 **Personal Records** grid, and **Biggest Climb** card (all tapping directly into `TripAnalyticsScreen`).

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language & UI | Kotlin `2.0.21`, Jetpack Compose (BOM `2024.09.00`), Material 3 |
| Lifecycle & State | `StateFlow`, `lifecycle-runtime-compose` `2.8.7`, `lifecycle-viewmodel-compose` `2.8.7` |
| Maps & Location | Mapbox Maps Android & Compose `11.9.0`, Play Services Location `21.3.0` |
| Local Database | Room `2.6.1` (KSP, schema v3 with `MIGRATION_1_2` and `MIGRATION_2_3`) |
| Visual Effects | Haze `1.3.1` frosted glass |
| Build | AGP `8.7.3`, `minSdk 24`, `compileSdk 35`, `targetSdk 35`, Java `11` |
| Testing | JUnit 4 (48 pure-JVM unit tests) |

---

## Project Structure

```text
app/src/main/java/com/example/aste/
├── MainActivity.kt
├── data/
│   ├── db/
│   │   ├── AppDatabase.kt              # Room v3 + migrations (1→2, 2→3)
│   │   ├── RideSessionDao.kt
│   │   └── entity/                     # RideSessionEntity, TrackPointEntity
│   ├── model/                          # TrackingUiState, GpsPowerMode
│   └── repository/
│       └── LocationRepository.kt       # Single source of truth, dedup, cache, recovery
├── navigation/
├── service/
│   └── LocationTrackingService.kt      # Foreground service & live notification
├── ui/
│   ├── components/                     # AppNavigationBar, FloatingChrome, MapDirectionButton,
│   │                                   # CombinedSpeedAltitudeGraph, SpeedGradientRouteMap
│   ├── screens/
│   │   ├── MainScreen.kt
│   │   ├── home/HomeScreen.kt
│   │   ├── history/HistoryScreen.kt, TripAnalyticsScreen.kt
│   │   └── profile/ProfileScreen.kt
│   ├── theme/
│   └── viewmodel/LocationViewModel.kt  # Idle foreground GPS owner + profile prefs
└── utils/
    ├── AltitudeFilter.kt               # Vertical accuracy gate, 5-sample median + EMA, dedup
    ├── Formatters.kt
    ├── GpxExporter.kt                  # GPX 1.1 export
    ├── LocationSettingsHelper.kt       # System location toggle observer
    ├── NetworkObserver.kt
    ├── ProfileStatsCalculator.kt
    ├── TripAnalytics.kt                # Gradient, peaks, replay, downsampling
    ├── TripHistoryGrouping.kt
    └── TripStatsCalculator.kt          # Haversine, outlier checks, crash recovery stats
```

---

## Setup & Building

### Prerequisites
- Android Studio (Ladybug or newer) / JDK 11+
- Android SDK `35`
- A **Mapbox public access token** (starts with `pk.`)

### Configure Mapbox Token
1. Copy `local.properties.example` to `local.properties` (already ignored by Git).
2. Add your Mapbox token:
   ```properties
   sdk.dir=C:\\path\\to\\Android\\Sdk
   MAPBOX_ACCESS_TOKEN=pk.your_mapbox_public_token_here
   ```
   > Never commit `local.properties` or real tokens.

### Build & Run Tests
```powershell
# Run all unit tests (48 tests)
.\gradlew.bat testDebugUnitTest --no-daemon

# Build debug APK (output: app\build\outputs\apk\debug\app-debug.apk)
.\gradlew.bat assembleDebug --no-daemon
```

Install on a connected device or emulator:
```powershell
adb install -r "app\build\outputs\apk\debug\app-debug.apk"
```

---

## Notes & Known Limitations
- **Debug APK size (~85 MB)**: Debug builds bundle all 4 CPU ABIs (`x86`, `x86_64`, `arm64-v8a`, `armeabi-v7a`) for emulator + device compatibility with R8 disabled. Release shrinking + ABI splits can reduce phone installs to ~20–26 MB.
- **16 KB page-size warning**: Mapbox `11.9.0` triggers a harmless compatibility dialog on Android 16/17 16 KB emulators; upgrading Mapbox `11.x` resolves it.
- **Room schemas**: Exported schema snapshots live in `app/schemas/com.example.aste.data.db.AppDatabase/` (`2.json`, `3.json`).
