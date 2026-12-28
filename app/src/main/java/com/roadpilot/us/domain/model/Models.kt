package com.roadpilot.us.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class LatLon(
    val lat: Double,
    val lon: Double,
)

@Serializable
data class TelemetrySnapshot(
    val lat: Double = 41.5868,
    val lon: Double = -93.6250,
    val speedMph: Double = 0.0,
    val bearingDeg: Double = 90.0,
    val cardinalHeading: String = "E",
    val altitudeFt: Double = 800.0,
    val gradePercent: Double = 0.0,
    val currentRoadName: String = "",
    val accuracyMeters: Float = 10f,
    val timestampEpochMs: Long = 0L,
    val isSimulated: Boolean = false,
)

@Serializable
data class TripConfig(
    val originLabel: String = "Des Moines, IA",
    val originLatLon: LatLon = LatLon(41.5868, -93.6250),
    val destinationLabel: String = "Cleveland, OH",
    val destinationLatLon: LatLon = LatLon(41.4993, -81.6944),
    val targetArrivalEpochMs: Long = 0L,
    val vehicleRangeMiles: Double = 420.0,
    val currentFuelPercent: Double = 78.0,
    val preferredCruiseMph: Int = 70,
    val maxLegalSpeedMph: Int = 75,
    val winterModeAuto: Boolean = true,
)

@Serializable
data class RoutePoint(
    val index: Int,
    val lat: Double,
    val lon: Double,
    val cumulativeMiles: Double,
    val baselineDurationMinutes: Double,
    val roadName: String = "",
    val timeZoneId: String = "America/Chicago",
)

@Serializable
data class NavStep(
    val index: Int,
    val instruction: String,
    val roadName: String = "",
    val maneuverType: String = "",
    val modifier: String = "",
    val distanceMiles: Double = 0.0,
    val durationMinutes: Double = 0.0,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

@Serializable
data class TripRoute(
    val originLabel: String,
    val destinationLabel: String,
    val totalMiles: Double,
    val totalBaselineMinutes: Double,
    val polylinePoints: List<LatLon>,
    val samplePoints: List<RoutePoint>,
    val navSteps: List<NavStep> = emptyList(),
    val fetchedAtEpochMs: Long = 0L,
)

@Serializable
data class HourlyWeatherSlot(
    val epochSeconds: Long,
    val tempF: Double,
    val precipInches: Double,
    val rainInches: Double,
    val snowInches: Double,
    val weatherCode: Int,
    val windMph: Double,
    val windGustMph: Double,
    val visibilityMeters: Double,
    val freezingLevelFt: Double,
)

@Serializable
data class WaypointWeather(
    val sampleIndex: Int,
    val lat: Double,
    val lon: Double,
    val timeZoneId: String,
    val sunriseEpochSec: Long? = null,
    val sunsetEpochSec: Long? = null,
    val hourlySlots: List<HourlyWeatherSlot>,
)

@Serializable
data class NwsAlert(
    val id: String,
    val event: String,
    val severity: String,
    val urgency: String,
    val headline: String,
    val description: String,
    val areaDesc: String,
    val onsetIso: String = "",
    val expiresIso: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

@Serializable
enum class StopType {
    STATE_REST_AREA,
    TRUCK_STOP,
    TRAVEL_PLAZA,
    FUEL_ONLY,
}

@Serializable
enum class OvernightStatus {
    ALLOWED,
    TIME_LIMITED,
    PROHIBITED,
}

@Serializable
data class OvernightRule(
    val stateCode: String,
    val status: OvernightStatus,
    val maxHours: Int? = null,
    val summary: String,
)

@Serializable
data class RestStop(
    val id: String,
    val name: String,
    val type: StopType,
    val brand: String = "",
    val lat: Double,
    val lon: Double,
    val stateCode: String = "",
    val mileAlongRoute: Double,
    val distanceAheadMiles: Double,
    val hasFuel: Boolean,
    val hasFood: Boolean,
    val hasShowers: Boolean,
    val overnightRule: OvernightRule,
)

@Serializable
data class HourRange(
    val startHour: Int,
    val endHour: Int,
)

@Serializable
data class CityTimingRule(
    val id: String,
    val cityName: String,
    val stateCode: String,
    val lat: Double,
    val lon: Double,
    val radiusMiles: Double = 28.0,
    val preferredStartHour: Int,
    val preferredEndHour: Int,
    val avoidPeakWindows: List<HourRange> = emptyList(),
    val winterOnly: Boolean = false,
    val note: String = "",
    val enabled: Boolean = true,
)

@Serializable
data class TimelinePointEvaluation(
    val samplePoint: RoutePoint,
    val etaEpochSec: Long,
    val localTimeFormatted: String,
    val timeZoneAbbr: String,
    val weatherSlot: HourlyWeatherSlot? = null,
    val stormSeverityScore: Int = 0,
    val hazardTags: List<String> = emptyList(),
    val metroStatus: String? = null,
    val isNight: Boolean = false,
    val isSunGlareWindow: Boolean = false,
    val fuelRemainingMiles: Double = 0.0,
)

@Serializable
enum class ScenarioType {
    KEEP_DRIVING,
    PULL_OVER_WAIT,
    SLEEP_AT_STOP,
    PACE_ADJUST,
}

@Serializable
data class OptimizationScenario(
    val id: String,
    val type: ScenarioType,
    val title: String,
    val headline: String,
    val rationale: String,
    val stopTarget: RestStop? = null,
    val waitMinutes: Int = 0,
    val recommendedCruiseMph: Int = 70,
    val projectedArrivalEpochSec: Long = 0L,
    val slackMinutes: Int = 0,
    val peakStormScore: Int = 0,
    val totalExposureScore: Int = 0,
    val metroScore: Int = 0,
    val hitsDeadline: Boolean = true,
)

@Serializable
data class TripIntelligence(
    val generatedAtEpochMs: Long,
    val telemetry: TelemetrySnapshot,
    val route: TripRoute,
    val timeline: List<TimelinePointEvaluation>,
    val activeAlerts: List<NwsAlert>,
    val upcomingStops: List<RestStop>,
    val topRecommendation: OptimizationScenario,
    val scenarios: List<OptimizationScenario>,
    val fuelWarnings: List<String>,
    val mountainPassWarnings: List<String>,
    val scannerLawWarning: String? = null,
    val stateTransitionNote: String? = null,
    val offlineCached: Boolean = false,
)

@Serializable
data class ScannerSystem(
    val shortName: String,
    val name: String,
    val city: String = "",
    val state: String = "",
    val county: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val distanceMiles: Double = 0.0,
    val active: Boolean = true,
)

@Serializable
data class ScannerCall(
    val id: String,
    val systemShortName: String,
    val talkgroupTag: String,
    val description: String,
    val audioUrl: String,
    val timestampEpochSec: Long,
    val durationSec: Int = 0,
)

@Serializable
data class ChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val timestampEpochMs: Long,
    val toolCallsUsed: List<String> = emptyList(),
)

@Serializable
data class ScannerLocationContext(
    val stateCode: String = "",
    val countyName: String = "",
    val city: String = "",
    val broadcastifyUrl: String = "",
)

@Serializable
data class CurrentTruckWeather(
    val tempF: Double,
    val conditionLabel: String,
    val weatherCode: Int,
    val windMph: Double,
    val windGustMph: Double,
    val windDirectionDeg: Double = 0.0,
    val windDirectionCardinal: String = "W",
    val precipInches: Double = 0.0,
    val snowInches: Double = 0.0,
    val visibilityMiles: Double = 10.0,
    val isFreezingRisk: Boolean = false,
    val fetchedAtEpochMs: Long = 0L,
)

@Serializable
data class IncomingWeatherPoint(
    val label: String,
    val bearingLabel: String,
    val distanceMiles: Int,
    val lat: Double,
    val lon: Double,
    val etaMinutes: Int = 0,
    val tempF: Double,
    val conditionLabel: String,
    val windGustMph: Double,
    val precipInches: Double,
    val stormSeverityScore: Int,
    val hazardTags: List<String> = emptyList(),
)

@Serializable
data class IncomingWeatherReport(
    val current: CurrentTruckWeather,
    val nextHoursAtTruck: List<IncomingWeatherPoint> = emptyList(),
    val aheadPoints: List<IncomingWeatherPoint> = emptyList(),
    val headline: String,
    val alerts: List<NwsAlert> = emptyList(),
)

@Serializable
data class FuelStation(
    val id: String,
    val name: String,
    val brand: String = "",
    val lat: Double,
    val lon: Double,
    val stateCode: String = "US",
    val distanceMiles: Double,
    val hasDiesel: Boolean = true,
    val is24Hours: Boolean = false,
    val estRegularPrice: Double,
    val estDieselPrice: Double,
    val priceNote: String = "Est. state avg",
    val address: String = "",
)

@Serializable
data class RadarDetectorAlert(
    val id: String,
    val source: String,
    val bandOrType: String,
    val message: String,
    val lat: Double,
    val lon: Double,
    val timestampEpochMs: Long,
)

@Serializable
data class CobraDeviceStatus(
    val deviceName: String? = null,
    val address: String? = null,
    val rssi: Int? = null,
    val isConnected: Boolean = false,
    val isScanning: Boolean = false,
    val bridgeEnabled: Boolean = false,
    val statusText: String = "Not paired — enable Drive Smarter bridge or scan BLE",
)

@Serializable
data class CrosswindInfo(
    val crosswindMph: Double,
    val headwindMph: Double,
    val sideLabel: String,
    val severity: String,
    val summary: String,
)

@Serializable
data class DriveTimerState(
    val continuousDriveSeconds: Long = 0L,
    val todayTotalDriveSeconds: Long = 0L,
    val currentBreakSeconds: Long = 0L,
    val isRolling: Boolean = false,
    val breakRecommended: Boolean = false,
)

@Serializable
data class SurveillanceCamera(
    val id: String,
    val type: String,
    val operatorName: String = "",
    val direction: String = "",
    val lat: Double,
    val lon: Double,
    val distanceMiles: Double = 0.0,
)

@Serializable
data class RoadIncident(
    val id: String,
    val type: String,
    val roadName: String,
    val direction: String = "",
    val description: String,
    val stateCode: String = "",
    val lat: Double,
    val lon: Double,
    val distanceMiles: Double = 0.0,
    val isFullClosure: Boolean = false,
)

@Serializable
enum class FoodCategory { RESTAURANT, FAST_FOOD }

@Serializable
data class FoodPlace(
    val id: String,
    val name: String,
    val category: FoodCategory,
    val cuisineType: String = "",
    val address: String = "",
    val stateCode: String = "US",
    val lat: Double,
    val lon: Double,
    val distanceMiles: Double,
)
