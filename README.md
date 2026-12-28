# RoadPilot US

An **Android & Android Auto** Kotlin/Jetpack Compose road-trip copilot built for long-distance highway travel across the United States—combining live weather/radar, road incident & camera feeds, fuel/food/rest-area discovery, crosswind & drive-timer alerts, and an AI voice copilot with offline fallback.

---

## Key Capabilities

- **Android Auto Integration (`androidx.car.app`):** Dedicated `RoadPilotCarAppService` with home, POI map, weather detail, place detail screens, and proactive car alert notifications.
- **Phone & Tablet Product Flavors:**
  - `phone` flavor: Streamlined phone & Android Auto experience.
  - `tablet` flavor: Expanded dashboard with scanner audio & Cobra integration (`ENABLE_SCANNER_AND_COBRA = true`).
- **AI Copilot + Offline Fallback:**
  - `GeminiCopilotClient` for conversational trip assistance and route context.
  - `OfflineCopilotFallback` + `UsRoadKnowledge` for zero-signal highway stretches.
  - `VoiceController` for hands-free interaction.
- **Live Road & Weather Telemetry:**
  - `WeatherClient` + `live_radar_map.html` + `CrosswindCalculator`
  - `RoadIncidentClient` (optional user-supplied TomTom API key) & `CameraClient`
  - `FuelClient`, `RestAreaClient`, `FoodClient`, `RoutingClient`
- **Proactive Safety & Trip Optimization:**
  - `TripOptimizer`, `DriveTimerTracker`, and `ProactiveAlertEngine`.

---

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose (Material 3), Coroutines, Kotlinx Serialization
- **Networking & Media:** OkHttp, Media3 ExoPlayer, Google Play Services Location
- **Automotive:** Android for Cars App Library (`androidx.car.app:app:1.4.0`)
- **Min SDK / Target SDK:** Android 10 (API 29) → Android 15 (API 35)

---

## Configuration & API Keys

No API keys are hardcoded or stored in this repository. Optional keys (such as **Gemini** and **TomTom** traffic/incidents) are entered directly inside the app's **Setup** screen and stored locally on the device.

### Building Locally
1. Open the project in **Android Studio** (or create a local `local.properties` with `sdk.dir=/path/to/Android/Sdk`).
2. Build either flavor:
   ```bash
   ./gradlew assemblePhoneDebug
   ./gradlew assembleTabletDebug
   ```

---

*Built by [Dylan Kone](https://github.com/dylankone) · [LinkedIn](https://www.linkedin.com/in/dylankone/)*
