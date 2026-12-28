package com.roadpilot.us.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.roadpilot.us.BuildConfig
import com.roadpilot.us.ai.CopilotToolHandler
import com.roadpilot.us.ai.GeminiCopilotClient
import com.roadpilot.us.ai.formatScannerSummaryForAi
import com.roadpilot.us.audio.ScannerAudioPlayer
import com.roadpilot.us.audio.VoiceController
import com.roadpilot.us.auto.CarAlertNotifier
import com.roadpilot.us.auto.RoadPilotCarStateStore
import com.roadpilot.us.data.local.CachedTripBundle
import com.roadpilot.us.data.local.LocalStorage
import com.roadpilot.us.data.network.CameraClient
import com.roadpilot.us.data.network.FoodClient
import com.roadpilot.us.data.network.FuelClient
import com.roadpilot.us.data.network.RestAreaClient
import com.roadpilot.us.data.network.RoadIncidentClient
import com.roadpilot.us.data.network.RoutingClient
import com.roadpilot.us.data.network.ScannerClient
import com.roadpilot.us.data.network.WeatherClient
import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.alerts.ProactiveAlertEngine
import com.roadpilot.us.domain.model.ChatMessage
import com.roadpilot.us.domain.model.CityTimingRule
import com.roadpilot.us.domain.model.CobraDeviceStatus
import com.roadpilot.us.domain.model.CrosswindInfo
import com.roadpilot.us.domain.model.CurrentTruckWeather
import com.roadpilot.us.domain.model.DriveTimerState
import com.roadpilot.us.domain.model.FoodPlace
import com.roadpilot.us.domain.model.FuelStation
import com.roadpilot.us.domain.model.IncomingWeatherReport
import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.NwsAlert
import com.roadpilot.us.domain.model.OptimizationScenario
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.RadarDetectorAlert
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.RoadIncident
import com.roadpilot.us.domain.model.ScannerCall
import com.roadpilot.us.domain.model.ScannerLocationContext
import com.roadpilot.us.domain.model.ScannerSystem
import com.roadpilot.us.domain.model.SurveillanceCamera
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.model.TripConfig
import com.roadpilot.us.domain.model.TripIntelligence
import com.roadpilot.us.domain.model.TripRoute
import com.roadpilot.us.domain.model.WaypointWeather
import com.roadpilot.us.domain.optimizer.TripOptimizer
import com.roadpilot.us.domain.util.AutoSyncPolicy
import com.roadpilot.us.domain.util.CrosswindCalculator
import com.roadpilot.us.domain.util.DriveTimerTracker
import com.roadpilot.us.domain.util.GeoUtils
import com.roadpilot.us.location.TripTrackingService
import com.roadpilot.us.radar.CobraBleMonitor
import com.roadpilot.us.radar.DriveSmarterBridgeService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.roundToInt

data class RoadPilotUiState(
    val config: TripConfig = TripConfig(),
    val hasActiveRoute: Boolean = false,
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
    val intelligence: TripIntelligence? = null,
    val currentWeather: CurrentTruckWeather? = null,
    val incomingWeather: IncomingWeatherReport? = null,
    val freeDriveStops: List<RestStop> = emptyList(),
    val nearbyFuelStations: List<FuelStation> = emptyList(),
    val isLoadingFuel: Boolean = false,
    val nearbyFoodPlaces: List<FoodPlace> = emptyList(),
    val isLoadingFood: Boolean = false,
    val radarAlerts: List<RadarDetectorAlert> = emptyList(),
    val cobraStatus: CobraDeviceStatus = CobraDeviceStatus(),
    val crosswindInfo: CrosswindInfo? = null,
    val currentRoadName: String = "",
    val driveTimer: DriveTimerState = DriveTimerState(),
    val avoidCamerasMode: Boolean = false,
    val surveillanceCameras: List<SurveillanceCamera> = emptyList(),
    val cameraAvoidanceNote: String? = null,
    val roadIncidents: List<RoadIncident> = emptyList(),
    val tomTomApiKey: String = "",
    val activeNavStepIndex: Int = 0,
    val distanceToNextTurnMiles: Double = 0.0,
    val navVoiceGuidanceEnabled: Boolean = true,
    val selectedScenarioId: String? = null,
    val cityRules: List<CityTimingRule> = UsRoadKnowledge.defaultCityTimingRules(),
    val scannerSystems: List<ScannerSystem> = emptyList(),
    val selectedScannerSystem: ScannerSystem? = null,
    val scannerCalls: List<ScannerCall> = emptyList(),
    val scannerLocation: ScannerLocationContext? = null,
    val isRefreshingTrip: Boolean = false,
    val statusBanner: String = "Free-Drive Mode — monitoring live weather, 200-mi stops & fuel",
    val chatMessages: List<ChatMessage> = listOf(
        ChatMessage(
            id = "welcome",
            isUser = false,
            text = if (BuildConfig.ENABLE_SCANNER_AND_COBRA) {
                "RoadPilot ready. Running live around your truck (or set a route anytime). Tap the mic to ask about incoming weather, 200-mi rest areas, fuel, or radar alerts."
            } else {
                "RoadPilot ready. Monitoring live weather, 200-mi rest areas, fuel, road closures, and cameras (set a route anytime). Tap the mic to ask RoadPilot."
            },
            timestampEpochMs = System.currentTimeMillis(),
        )
    ),
    val isCopilotThinking: Boolean = false,
    val geminiApiKey: String = "",
    val geminiModel: String = GeminiCopilotClient.DEFAULT_MODEL,
    val autoSpeak: Boolean = true,
    val autoMuteRestrictedScanner: Boolean = true,
    val keepScreenOn: Boolean = true,
    val proactiveSpokenAlerts: Boolean = true,
    val continuousAutoSync: Boolean = true,
    val lastLiveSyncEpochMs: Long = 0L,
    val lastAutoAlert: String? = null,
    val simulationRunning: Boolean = false,
    val simSpeedMph: Int = 72,
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val partialTranscript: String = "",
    val scannerPlaying: Boolean = false,
    val currentScannerCall: ScannerCall? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = LocalStorage(application)
    private val routingClient = RoutingClient()
    private val weatherClient = WeatherClient()
    private val restAreaClient = RestAreaClient()
    private val fuelClient = FuelClient()
    private val foodClient = FoodClient()
    private val cameraClient = CameraClient()
    private val roadIncidentClient = RoadIncidentClient()
    private val scannerClient = ScannerClient()
    private val optimizer = TripOptimizer()
    private val proactiveAlertEngine = ProactiveAlertEngine()
    private val geminiClient = GeminiCopilotClient()
    private val driveTimerTracker = DriveTimerTracker(storage.todayDriveSeconds)
    val voiceController = VoiceController(application)
    val scannerPlayer = ScannerAudioPlayer(application)
    val cobraBleMonitor = CobraBleMonitor(application)

    private val _uiState = MutableStateFlow(RoadPilotUiState())
    val uiState: StateFlow<RoadPilotUiState> = _uiState.asStateFlow()

    private var cachedWeather: Map<Int, WaypointWeather> = emptyMap()
    private var cachedAlerts: List<NwsAlert> = emptyList()
    private var cachedStops: List<RestStop> = emptyList()
    private var cachedRoute: TripRoute? = null
    private var lastInteractionId: String? = null
    private var simulationJob: Job? = null
    private var driveTimerJob: Job? = null
    private var autoSyncTimerJob: Job? = null
    private var simMile: Double = 0.0
    private var lastFreeDriveLatLon: LatLon? = null
    private var lastFreeDriveFetchMs: Long = 0L
    private var lastNearbySyncLatLon: LatLon? = null
    private var lastNearbySyncMs: Long = 0L
    private var lastCorridorSyncLatLon: LatLon? = null
    private var lastCorridorSyncMs: Long = 0L
    private var lastSpokenRadarAlertId: String? = null
    private var lastOdometerLatLon: LatLon? = null
    private var lastRoadLookupLatLon: LatLon? = null
    private var lastRoadLookupMs: Long = 0L
    private val spokenNavStepCues = mutableSetOf<String>()

    init {
        val bundle = storage.loadBundle()
        val baseCfg = if (bundle.config.targetArrivalEpochMs == 0L) {
            bundle.config.copy(
                targetArrivalEpochMs = System.currentTimeMillis() + 14L * 3600L * 1000L
            )
        } else {
            bundle.config
        }
        val initialConfig = baseCfg.copy(currentFuelPercent = storage.autoFuelPercent)
        cachedRoute = if (storage.freeDriveMode) null else bundle.route
        cachedWeather = if (storage.freeDriveMode) emptyMap() else bundle.weatherBySample
        cachedAlerts = if (storage.freeDriveMode) emptyList() else bundle.alerts
        cachedStops = if (storage.freeDriveMode) emptyList() else bundle.restStops

        _uiState.update {
            it.copy(
                config = initialConfig,
                hasActiveRoute = cachedRoute != null,
                cityRules = bundle.cityRules,
                geminiApiKey = storage.geminiApiKey,
                geminiModel = storage.geminiModel,
                autoSpeak = storage.autoSpeakGuidance,
                autoMuteRestrictedScanner = storage.autoMuteRestrictedScanner,
                keepScreenOn = storage.keepScreenOn,
                proactiveSpokenAlerts = storage.proactiveSpokenAlerts,
                avoidCamerasMode = storage.avoidCamerasMode,
                continuousAutoSync = storage.continuousAutoSync,
                tomTomApiKey = storage.tomTomApiKey,
                driveTimer = driveTimerTracker.currentState(false),
            )
        }
        if (BuildConfig.ENABLE_SCANNER_AND_COBRA) {
            cobraBleMonitor.refreshBridgeState()
        }
        RoadPilotCarStateStore.onRefreshRequested = { refreshActiveMode() }
        RoadPilotCarStateStore.onToggleAvoidCameras = { setAvoidCamerasMode(!_uiState.value.avoidCamerasMode) }
        RoadPilotCarStateStore.onResetFuelFull = { resetFuelFull() }
        TripTrackingService.onStoppedFromNotification = { setContinuousAutoSync(false) }
        viewModelScope.launch {
            _uiState.collect { st ->
                RoadPilotCarStateStore.publish(st)
            }
        }

        if (storage.continuousAutoSync) {
            startBackgroundLoops()
        }

        // Observe live GPS / simulated telemetry
        viewModelScope.launch {
            TripTrackingService.telemetryFlow.collect { snap ->
                // Auto-track fuel range based on GPS miles driven
                val prevOdo = lastOdometerLatLon
                if (prevOdo != null) {
                    val moved = GeoUtils.milesBetween(prevOdo.lat, prevOdo.lon, snap.lat, snap.lon)
                    if (moved in 0.05..20.0) {
                        val range = _uiState.value.config.vehicleRangeMiles.coerceAtLeast(100.0)
                        val usedPct = (moved / range) * 100.0
                        val newPct = (_uiState.value.config.currentFuelPercent - usedPct).coerceIn(1.0, 100.0)
                        storage.autoFuelPercent = newPct
                        _uiState.update { it.copy(config = it.config.copy(currentFuelPercent = newPct)) }
                        lastOdometerLatLon = LatLon(snap.lat, snap.lon)
                    }
                } else {
                    lastOdometerLatLon = LatLon(snap.lat, snap.lon)
                }

                // Live crosswind relative to truck heading
                val cw = _uiState.value.currentWeather
                val cross = cw?.let {
                    CrosswindCalculator.calculate(it.windMph, it.windGustMph, it.windDirectionDeg, snap.bearingDeg)
                }

                _uiState.update {
                    it.copy(
                        telemetry = snap.copy(currentRoadName = it.currentRoadName),
                        crosswindInfo = cross ?: it.crosswindInfo,
                    )
                }

                val shouldAutoFollow = _uiState.value.continuousAutoSync || snap.isSimulated
                if (shouldAutoFollow) {
                    // Throttled reverse lookup for current road/highway name
                    val prevRoadPt = lastRoadLookupLatLon
                    val roadMoved = if (prevRoadPt == null) 999.0 else GeoUtils.milesBetween(prevRoadPt.lat, prevRoadPt.lon, snap.lat, snap.lon)
                    val roadElapsed = System.currentTimeMillis() - lastRoadLookupMs
                    if (prevRoadPt == null || (roadMoved >= 0.8 && roadElapsed >= 25_000L)) {
                        lastRoadLookupLatLon = LatLon(snap.lat, snap.lon)
                        lastRoadLookupMs = System.currentTimeMillis()
                        viewModelScope.launch {
                            val roadName = routingClient.reverseLookupCurrentRoad(snap.lat, snap.lon)
                            if (!roadName.isNullOrBlank()) {
                                _uiState.update { st ->
                                    st.copy(
                                        currentRoadName = roadName,
                                        telemetry = st.telemetry.copy(currentRoadName = roadName),
                                    )
                                }
                            }
                        }
                    }
                }

                val route = cachedRoute
                if (route != null) {
                    updateActiveNavStep(snap, route)
                    recomputeOptimization(offline = false)
                }
                if (_uiState.value.continuousAutoSync) {
                    evaluateAutoSync()
                }
            }
        }

        if (BuildConfig.ENABLE_SCANNER_AND_COBRA) {
            viewModelScope.launch {
                DriveSmarterBridgeService.alertsFlow.collect { alerts ->
                    _uiState.update { it.copy(radarAlerts = alerts) }
                    val newest = alerts.firstOrNull()
                    if (newest != null && newest.id != lastSpokenRadarAlertId) {
                        lastSpokenRadarAlertId = newest.id
                        if (_uiState.value.autoSpeak) {
                            voiceController.speak("Radar alert: ${newest.bandOrType}. ${newest.message}")
                        }
                    }
                }
            }
            viewModelScope.launch {
                cobraBleMonitor.status.collect { st ->
                    _uiState.update { it.copy(cobraStatus = st) }
                }
            }
        }

        viewModelScope.launch {
            voiceController.isListening.collect { v -> _uiState.update { it.copy(isListening = v) } }
        }
        viewModelScope.launch {
            voiceController.isSpeaking.collect { v -> _uiState.update { it.copy(isSpeaking = v) } }
        }
        viewModelScope.launch {
            voiceController.partialTranscript.collect { v -> _uiState.update { it.copy(partialTranscript = v) } }
        }
        viewModelScope.launch {
            scannerPlayer.isPlaying.collect { v -> _uiState.update { it.copy(scannerPlaying = v) } }
        }
        viewModelScope.launch {
            scannerPlayer.currentCall.collect { v -> _uiState.update { it.copy(currentScannerCall = v) } }
        }

        if (storage.continuousAutoSync) {
            if (cachedRoute != null) {
                recomputeOptimization(offline = true)
                refreshRouteAndIntelligence(recalculateRoute = false)
            } else {
                refreshFreeDriveIntel()
            }
        } else {
            TripTrackingService.stop(getApplication())
            if (cachedRoute != null) {
                recomputeOptimization(offline = true)
            }
            _uiState.update {
                it.copy(statusBanner = "Standby Mode (Zero Battery) — turn Auto-Sync ON when driving")
            }
        }
    }

    private fun startBackgroundLoops() {
        if (driveTimerJob?.isActive != true) {
            driveTimerJob = viewModelScope.launch {
                var ticks = 0
                while (isActive) {
                    delay(1000L)
                    val spd = _uiState.value.telemetry.speedMph
                    val timerState = driveTimerTracker.onTick(spd, 1L)
                    _uiState.update { it.copy(driveTimer = timerState) }
                    ticks++
                    if (ticks % 15 == 0) {
                        storage.todayDriveSeconds = timerState.todayTotalDriveSeconds
                    }
                }
            }
        }
        if (autoSyncTimerJob?.isActive != true) {
            autoSyncTimerJob = viewModelScope.launch {
                while (isActive) {
                    delay(30_000L)
                    evaluateAutoSync()
                }
            }
        }
    }

    private fun stopBackgroundLoops() {
        driveTimerJob?.cancel()
        driveTimerJob = null
        autoSyncTimerJob?.cancel()
        autoSyncTimerJob = null
    }

    fun startTrackingService() {
        if (_uiState.value.continuousAutoSync) {
            TripTrackingService.start(getApplication())
        } else {
            TripTrackingService.stop(getApplication())
        }
    }

    fun loadPresetCorridor(
        originLabel: String,
        origin: LatLon,
        destLabel: String,
        dest: LatLon,
        deadlineHoursFromNow: Int,
    ) {
        val updated = _uiState.value.config.copy(
            originLabel = originLabel,
            originLatLon = origin,
            destinationLabel = destLabel,
            destinationLatLon = dest,
            targetArrivalEpochMs = System.currentTimeMillis() + deadlineHoursFromNow * 3600_000L,
        )
        _uiState.update { it.copy(config = updated, lastAutoAlert = null) }
        proactiveAlertEngine.reset()
        spokenNavStepCues.clear()
        simMile = 0.0
        TripTrackingService.publishSimulatedTelemetry(
            TelemetrySnapshot(
                lat = origin.lat,
                lon = origin.lon,
                speedMph = updated.preferredCruiseMph.toDouble(),
                bearingDeg = 88.0,
                cardinalHeading = "E",
                timestampEpochMs = System.currentTimeMillis(),
                isSimulated = _uiState.value.simulationRunning,
            )
        )
        refreshRouteAndIntelligence(recalculateRoute = true)
    }

    fun planCustomTrip(
        originInput: String,
        useCurrentGpsAsOrigin: Boolean,
        destinationInput: String,
        deadlineHoursFromNow: Int,
        fuelPercent: Double,
        vehicleRangeMiles: Double,
        cruiseMph: Int,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingTrip = true, statusBanner = "Geocoding route endpoints...") }
            val currentSnap = _uiState.value.telemetry
            val originGeo = if (useCurrentGpsAsOrigin) {
                "Current GPS" to LatLon(currentSnap.lat, currentSnap.lon)
            } else {
                val res = routingClient.geocodeUsPlace(originInput)
                if (res == null) {
                    _uiState.update { it.copy(isRefreshingTrip = false, statusBanner = "Could not find origin: $originInput") }
                    return@launch
                }
                res.displayName to res.latLon
            }

            val destRes = routingClient.geocodeUsPlace(destinationInput)
            if (destRes == null) {
                _uiState.update { it.copy(isRefreshingTrip = false, statusBanner = "Could not find destination: $destinationInput") }
                return@launch
            }

            val updatedConfig = _uiState.value.config.copy(
                originLabel = originGeo.first,
                originLatLon = originGeo.second,
                destinationLabel = destRes.displayName,
                destinationLatLon = destRes.latLon,
                targetArrivalEpochMs = System.currentTimeMillis() + deadlineHoursFromNow.coerceAtLeast(1) * 3600_000L,
                currentFuelPercent = fuelPercent.coerceIn(5.0, 100.0),
                vehicleRangeMiles = vehicleRangeMiles.coerceIn(120.0, 800.0),
                preferredCruiseMph = cruiseMph.coerceIn(50, 85),
            )
            storage.autoFuelPercent = updatedConfig.currentFuelPercent
            storage.freeDriveMode = false
            spokenNavStepCues.clear()
            _uiState.update {
                it.copy(
                    config = updatedConfig,
                    hasActiveRoute = true,
                    activeNavStepIndex = 0,
                    lastAutoAlert = null,
                )
            }
            proactiveAlertEngine.reset()
        spokenNavStepCues.clear()
            simMile = 0.0
            refreshRouteAndIntelligence(recalculateRoute = true)
        }
    }

    fun startQuickNavigation(destinationQuery: String) {
        val cfg = _uiState.value.config
        planCustomTrip(
            originInput = "Current GPS",
            useCurrentGpsAsOrigin = true,
            destinationInput = destinationQuery,
            deadlineHoursFromNow = 12,
            fuelPercent = cfg.currentFuelPercent,
            vehicleRangeMiles = cfg.vehicleRangeMiles,
            cruiseMph = cfg.preferredCruiseMph,
        )
    }

    fun setNavVoiceGuidance(enabled: Boolean) {
        _uiState.update { it.copy(navVoiceGuidanceEnabled = enabled) }
        if (!enabled) {
            voiceController.stopSpeaking()
        }
    }

    private fun updateActiveNavStep(snap: TelemetrySnapshot, route: TripRoute) {
        val steps = route.navSteps
        if (steps.isEmpty()) return
        var idx = _uiState.value.activeNavStepIndex.coerceIn(0, steps.lastIndex)
        val curStep = steps[idx]
        val distToCur = GeoUtils.milesBetween(snap.lat, snap.lon, curStep.lat, curStep.lon)

        // Advance if passed current step or closer to a subsequent step
        if (idx < steps.lastIndex && distToCur <= 0.12) {
            idx++
        } else if (idx + 1 < steps.size) {
            val nextDist = GeoUtils.milesBetween(snap.lat, snap.lon, steps[idx + 1].lat, steps[idx + 1].lon)
            if (nextDist < distToCur && distToCur < 0.45) {
                idx++
            }
        }

        val activeStep = steps[idx]
        val distMiles = GeoUtils.milesBetween(snap.lat, snap.lon, activeStep.lat, activeStep.lon)
        _uiState.update {
            it.copy(
                activeNavStepIndex = idx,
                distanceToNextTurnMiles = distMiles,
            )
        }

        if (_uiState.value.autoSpeak && _uiState.value.navVoiceGuidanceEnabled) {
            if (distMiles <= 0.25 && spokenNavStepCues.add("${idx}_025")) {
                voiceController.speak("In a quarter mile, ${activeStep.instruction}")
            } else if (distMiles <= 1.0 && distMiles > 0.35 && spokenNavStepCues.add("${idx}_100")) {
                voiceController.speak("In 1 mile, ${activeStep.instruction}")
            }
        }
    }

    fun clearRoute() {
        simulationJob?.cancel()
        storage.freeDriveMode = true
        cachedRoute = null
        cachedWeather = emptyMap()
        cachedAlerts = emptyList()
        cachedStops = emptyList()
        proactiveAlertEngine.reset()
        spokenNavStepCues.clear()
        storage.saveBundle(
            CachedTripBundle(
                config = _uiState.value.config,
                route = null,
                weatherBySample = emptyMap(),
                alerts = emptyList(),
                restStops = emptyList(),
                cityRules = _uiState.value.cityRules,
                cachedAtEpochMs = System.currentTimeMillis(),
            )
        )
        _uiState.update {
            it.copy(
                hasActiveRoute = false,
                intelligence = null,
                selectedScenarioId = null,
                lastAutoAlert = null,
                simulationRunning = false,
                statusBanner = "Free-Drive Mode — loading incoming weather, 200-mi stops & fuel",
            )
        }
        refreshFreeDriveIntel()
    }

    fun refreshActiveMode() {
        if (!_uiState.value.continuousAutoSync) {
            val prevSnap = _uiState.value.telemetry
            TripTrackingService.fetchOneShotLocation(getApplication()) { fresh ->
                if (GeoUtils.milesBetween(prevSnap.lat, prevSnap.lon, fresh.lat, fresh.lon) > 1.0) {
                    performActiveRefresh()
                }
            }
        }
        performActiveRefresh()
    }

    private fun performActiveRefresh() {
        if (cachedRoute != null) {
            refreshRouteAndIntelligence(recalculateRoute = false)
        } else {
            refreshFreeDriveIntel()
        }
    }

    fun refreshFreeDriveIntel() {
        val snapNow = _uiState.value.telemetry
        val nowMs = System.currentTimeMillis()
        lastFreeDriveLatLon = LatLon(snapNow.lat, snapNow.lon)
        lastFreeDriveFetchMs = nowMs
        lastCorridorSyncLatLon = LatLon(snapNow.lat, snapNow.lon)
        lastCorridorSyncMs = nowMs
        lastNearbySyncLatLon = LatLon(snapNow.lat, snapNow.lon)
        lastNearbySyncMs = nowMs
        refreshNearbyFuelStations()
        refreshNearbyFoodPlaces()
        viewModelScope.launch {
            val snap = _uiState.value.telemetry
            _uiState.update { it.copy(isRefreshingTrip = true, statusBanner = "Syncing incoming weather, 200-mi stops & fuel...") }

            val locCtx = weatherClient.lookupNwsLocationContext(snap.lat, snap.lon)
            if (locCtx != null) {
                _uiState.update { it.copy(scannerLocation = locCtx) }
            }

            val incoming = weatherClient.fetchCurrentAndIncomingWeather(snap.lat, snap.lon, snap.bearingDeg, snap.speedMph)
            val stops = restAreaClient.fetchStopsAheadFreeDrive(snap.lat, snap.lon, snap.bearingDeg, snap.speedMph, maxMilesAhead = 200.0)
            if (stops.isNotEmpty()) {
                _uiState.update { it.copy(freeDriveStops = stops) }
            }
            val stateHint = locCtx?.stateCode.orEmpty()
            val cameras = cameraClient.fetchCamerasNearTruck(snap.lat, snap.lon, radiusMiles = 28.0)
            val incidents = roadIncidentClient.fetchLiveIncidents(
                lat = snap.lat,
                lon = snap.lon,
                stateCode = stateHint,
                tomTomApiKey = _uiState.value.tomTomApiKey,
            )

            val cw = incoming?.current
            val cross = cw?.let { CrosswindCalculator.calculate(it.windMph, it.windGustMph, it.windDirectionDeg, snap.bearingDeg) }

            val extraAlerts = if (_uiState.value.proactiveSpokenAlerts) {
                proactiveAlertEngine.evaluateClosuresAndCameras(incidents, cameras, _uiState.value.avoidCamerasMode)
            } else emptyList()
            if (extraAlerts.isNotEmpty()) {
                val combinedExtra = extraAlerts.joinToString(" ")
                CarAlertNotifier.postAlert(getApplication(), "RoadPilot Closure / Camera Alert", combinedExtra, "extra_free")
                if (_uiState.value.autoSpeak) {
                    voiceController.speak(combinedExtra)
                }
            }

            _uiState.update {
                it.copy(
                    isRefreshingTrip = false,
                    hasActiveRoute = false,
                    currentWeather = cw ?: it.currentWeather,
                    crosswindInfo = cross ?: it.crosswindInfo,
                    incomingWeather = incoming ?: it.incomingWeather,
                    freeDriveStops = stops.ifEmpty { it.freeDriveStops },
                    surveillanceCameras = cameras,
                    roadIncidents = incidents,
                    cameraAvoidanceNote = null,
                    lastAutoAlert = extraAlerts.firstOrNull() ?: it.lastAutoAlert,
                    lastLiveSyncEpochMs = System.currentTimeMillis(),
                    statusBanner = incoming?.headline ?: "Free-Drive Mode • ${stops.size} stops (200 mi)",
                )
            }
            TripTrackingService.updateHeadline(incoming?.headline ?: "Free-Drive monitoring active")
        }
    }

    fun resetFuelFull() {
        storage.autoFuelPercent = 100.0
        _uiState.update {
            it.copy(
                config = it.config.copy(currentFuelPercent = 100.0),
                statusBanner = "Tank reset to 100% (~${it.config.vehicleRangeMiles.roundToInt()} mi range)",
            )
        }
    }

    fun resetDriveTimer() {
        val state = driveTimerTracker.resetContinuousAndBreak()
        _uiState.update { it.copy(driveTimer = state) }
    }

    fun setAvoidCamerasMode(enabled: Boolean) {
        storage.avoidCamerasMode = enabled
        _uiState.update { it.copy(avoidCamerasMode = enabled, cameraAvoidanceNote = null) }
        if (cachedRoute != null) {
            refreshRouteAndIntelligence(recalculateRoute = true)
        }
    }

    fun setContinuousAutoSync(enabled: Boolean) {
        storage.continuousAutoSync = enabled
        _uiState.update { it.copy(continuousAutoSync = enabled) }
        if (enabled) {
            val app = getApplication<Application>()
            val fine = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (fine || coarse) {
                TripTrackingService.start(app)
            }
            startBackgroundLoops()
            _uiState.update { it.copy(statusBanner = "Auto-Sync & Live GPS ON — syncing live data...") }
            refreshActiveMode()
        } else {
            stopBackgroundLoops()
            simulationJob?.cancel()
            TripTrackingService.stop(getApplication())
            voiceController.stopSpeaking()
            _uiState.update {
                it.copy(
                    simulationRunning = false,
                    isRefreshingTrip = false,
                    statusBanner = "Standby Mode (Zero Battery) — GPS & Auto-Sync OFF",
                )
            }
        }
    }

    private fun evaluateAutoSync() {
        val st = _uiState.value
        val snap = st.telemetry
        val now = System.currentTimeMillis()

        val prevCorridor = lastCorridorSyncLatLon
        val corridorMoved = if (prevCorridor == null) 999.0 else GeoUtils.milesBetween(prevCorridor.lat, prevCorridor.lon, snap.lat, snap.lon)
        val corridorElapsed = now - lastCorridorSyncMs

        if (prevCorridor == null || AutoSyncPolicy.shouldRunCorridorSync(st.continuousAutoSync, st.isRefreshingTrip, corridorMoved, corridorElapsed)) {
            if (st.continuousAutoSync) {
                lastCorridorSyncLatLon = LatLon(snap.lat, snap.lon)
                lastCorridorSyncMs = now
                lastNearbySyncLatLon = LatLon(snap.lat, snap.lon)
                lastNearbySyncMs = now
                refreshActiveMode()
                return
            }
        }

        val prevNearby = lastNearbySyncLatLon
        val nearbyMoved = if (prevNearby == null) 999.0 else GeoUtils.milesBetween(prevNearby.lat, prevNearby.lon, snap.lat, snap.lon)
        val nearbyElapsed = now - lastNearbySyncMs

        if (AutoSyncPolicy.shouldRunNearbySync(st.continuousAutoSync, st.isLoadingFuel || st.isLoadingFood, nearbyMoved, nearbyElapsed)) {
            lastNearbySyncLatLon = LatLon(snap.lat, snap.lon)
            lastNearbySyncMs = now
            refreshNearbyFuelStations()
            refreshNearbyFoodPlaces()
            viewModelScope.launch {
                val roadName = routingClient.reverseLookupCurrentRoad(snap.lat, snap.lon)
                if (!roadName.isNullOrBlank()) {
                    _uiState.update { cur ->
                        cur.copy(
                            currentRoadName = roadName,
                            telemetry = cur.telemetry.copy(currentRoadName = roadName),
                        )
                    }
                }
            }
        }
    }

    fun updateTomTomApiKey(key: String) {
        storage.tomTomApiKey = key
        _uiState.update { it.copy(tomTomApiKey = key.trim()) }
    }

    fun refreshNearbyFuelStations() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFuel = true) }
            val snap = _uiState.value.telemetry
            val stateHint = _uiState.value.scannerLocation?.stateCode?.ifBlank { null }
                ?: UsRoadKnowledge.stateBoundsEstimate(snap.lat, snap.lon)
            val stations = fuelClient.fetchNearbyStations(snap.lat, snap.lon, stateHint)
            _uiState.update { st ->
                val kept = if (stations.isEmpty() && st.nearbyFuelStations.isNotEmpty()) {
                    val first = st.nearbyFuelStations.first()
                    if (GeoUtils.milesBetween(snap.lat, snap.lon, first.lat, first.lon) < 50.0) {
                        st.nearbyFuelStations
                    } else {
                        stations
                    }
                } else {
                    stations
                }
                st.copy(
                    isLoadingFuel = false,
                    nearbyFuelStations = kept,
                    lastLiveSyncEpochMs = if (stations.isNotEmpty()) System.currentTimeMillis() else st.lastLiveSyncEpochMs,
                )
            }
        }
    }

    fun refreshNearbyFoodPlaces() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFood = true) }
            val snap = _uiState.value.telemetry
            val stateHint = _uiState.value.scannerLocation?.stateCode?.ifBlank { null }
                ?: UsRoadKnowledge.stateBoundsEstimate(snap.lat, snap.lon)
            val places = foodClient.fetchNearbyFood(snap.lat, snap.lon, stateHint)
            _uiState.update { st ->
                val kept = if (places.isEmpty() && st.nearbyFoodPlaces.isNotEmpty()) {
                    val first = st.nearbyFoodPlaces.first()
                    if (GeoUtils.milesBetween(snap.lat, snap.lon, first.lat, first.lon) < 30.0) {
                        st.nearbyFoodPlaces
                    } else {
                        places
                    }
                } else {
                    places
                }
                st.copy(
                    isLoadingFood = false,
                    nearbyFoodPlaces = kept,
                    lastLiveSyncEpochMs = if (places.isNotEmpty()) System.currentTimeMillis() else st.lastLiveSyncEpochMs,
                )
            }
        }
    }

    fun refreshRestStops() {
        viewModelScope.launch {
            val snap = _uiState.value.telemetry
            val route = cachedRoute
            if (route != null) {
                val currentMile = GeoUtils.nearestRouteMile(snap.lat, snap.lon, route.samplePoints)
                val stops = restAreaClient.fetchStopsAhead(currentMile, route.samplePoints, maxMilesAhead = 200.0)
                if (stops.isNotEmpty()) {
                    cachedStops = stops
                    recomputeOptimization(offline = false)
                }
            } else {
                val stops = restAreaClient.fetchStopsAheadFreeDrive(
                    lat = snap.lat,
                    lon = snap.lon,
                    bearingDeg = snap.bearingDeg,
                    speedMph = snap.speedMph,
                    maxMilesAhead = 200.0,
                )
                if (stops.isNotEmpty()) {
                    _uiState.update { it.copy(freeDriveStops = stops) }
                }
            }
        }
    }

    fun scanForCobraRad480i() {
        if (!BuildConfig.ENABLE_SCANNER_AND_COBRA) return
        cobraBleMonitor.scanAndConnect()
    }

    fun disconnectCobra() {
        if (!BuildConfig.ENABLE_SCANNER_AND_COBRA) return
        cobraBleMonitor.disconnect()
    }

    fun refreshBridgeStatus() {
        if (!BuildConfig.ENABLE_SCANNER_AND_COBRA) return
        cobraBleMonitor.refreshBridgeState()
    }

    fun dropRadarReportPin(bandOrType: String, message: String) {
        if (!BuildConfig.ENABLE_SCANNER_AND_COBRA) return
        val snap = _uiState.value.telemetry
        DriveSmarterBridgeService.pushAlert(
            source = "Driver Pin",
            bandOrType = bandOrType,
            message = message,
            lat = snap.lat,
            lon = snap.lon,
        )
    }

    fun refreshRouteAndIntelligence(recalculateRoute: Boolean = false) {
        val snapNow = _uiState.value.telemetry
        val nowMs = System.currentTimeMillis()
        lastCorridorSyncLatLon = LatLon(snapNow.lat, snapNow.lon)
        lastCorridorSyncMs = nowMs
        lastNearbySyncLatLon = LatLon(snapNow.lat, snapNow.lon)
        lastNearbySyncMs = nowMs
        refreshNearbyFuelStations()
        refreshNearbyFoodPlaces()
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingTrip = true, statusBanner = "Fetching route, time-shifted weather, NWS alerts & stops...") }
            val cfg = _uiState.value.config
            val snap = _uiState.value.telemetry

            var avoidanceNote: String? = null
            val route = if (recalculateRoute || cachedRoute == null) {
                if (_uiState.value.avoidCamerasMode) {
                    val alts = routingClient.fetchDrivingRouteAlternatives(
                        originLabel = cfg.originLabel,
                        origin = cfg.originLatLon,
                        destinationLabel = cfg.destinationLabel,
                        destination = cfg.destinationLatLon,
                    ).getOrNull().orEmpty()
                    if (alts.size > 1) {
                        val cams = cameraClient.fetchCamerasInCorridor(alts[0].samplePoints, snap.lat, snap.lon)
                        val rankedAlts = alts.map { alt ->
                            alt to CameraClient.countCamerasNearPolyline(cams, alt.polylinePoints)
                        }.sortedBy { it.second }
                        val best = rankedAlts.first()
                        val defaultCams = rankedAlts.firstOrNull { it.first == alts[0] }?.second ?: best.second
                        avoidanceNote = if (best.second < defaultCams) {
                            "Avoid Cameras chose alt route (${best.second} cams vs $defaultCams on primary)"
                        } else {
                            "Avoid Cameras active (${best.second} cameras near route)"
                        }
                        best.first
                    } else {
                        alts.firstOrNull() ?: cachedRoute
                    }
                } else {
                    routingClient.fetchDrivingRoute(
                        originLabel = cfg.originLabel,
                        origin = cfg.originLatLon,
                        destinationLabel = cfg.destinationLabel,
                        destination = cfg.destinationLatLon,
                    ).getOrNull() ?: cachedRoute
                }
            } else {
                cachedRoute
            }

            if (route == null) {
                _uiState.update {
                    it.copy(
                        isRefreshingTrip = false,
                        statusBanner = "Offline & no cached route available yet.",
                    )
                }
                return@launch
            }
            cachedRoute = route

            val currentMile = GeoUtils.nearestRouteMile(snap.lat, snap.lon, route.samplePoints)
            val weatherMap = weatherClient.fetchRouteWeather(route.samplePoints)
            if (weatherMap.isNotEmpty()) cachedWeather = weatherMap

            val alerts = weatherClient.fetchNwsAlertsAlongRoute(route.samplePoints)
            cachedAlerts = alerts

            val stops = restAreaClient.fetchStopsAhead(currentMile, route.samplePoints, maxMilesAhead = 200.0)
            if (stops.isNotEmpty()) {
                cachedStops = stops
                recomputeOptimization(offline = false)
            }

            val locCtx = weatherClient.lookupNwsLocationContext(snap.lat, snap.lon)
            if (locCtx != null) {
                _uiState.update { it.copy(scannerLocation = locCtx) }
                if (BuildConfig.ENABLE_SCANNER_AND_COBRA &&
                    _uiState.value.autoMuteRestrictedScanner &&
                    UsRoadKnowledge.scannerLawWarningForState(locCtx.stateCode) != null &&
                    _uiState.value.scannerPlaying
                ) {
                    scannerPlayer.stop()
                }
            }

            val incoming = weatherClient.fetchCurrentAndIncomingWeather(snap.lat, snap.lon, snap.bearingDeg, snap.speedMph)
            val stateHint = locCtx?.stateCode.orEmpty()
            val cameras = cameraClient.fetchCamerasInCorridor(route.samplePoints, snap.lat, snap.lon)
            val incidents = roadIncidentClient.fetchLiveIncidents(
                lat = snap.lat,
                lon = snap.lon,
                stateCode = stateHint,
                routeSamples = route.samplePoints,
                tomTomApiKey = _uiState.value.tomTomApiKey,
            )
            val cw = incoming?.current
            val cross = cw?.let { CrosswindCalculator.calculate(it.windMph, it.windGustMph, it.windDirectionDeg, snap.bearingDeg) }

            val extraAlerts = if (_uiState.value.proactiveSpokenAlerts) {
                proactiveAlertEngine.evaluateClosuresAndCameras(incidents, cameras, _uiState.value.avoidCamerasMode)
            } else emptyList()
            if (extraAlerts.isNotEmpty()) {
                val combinedExtra = extraAlerts.joinToString(" ")
                CarAlertNotifier.postAlert(getApplication(), "RoadPilot Closure / Camera Alert", combinedExtra, "extra_route")
                if (_uiState.value.autoSpeak) {
                    voiceController.speak(combinedExtra)
                }
            }

            _uiState.update {
                it.copy(
                    hasActiveRoute = true,
                    currentWeather = cw ?: it.currentWeather,
                    crosswindInfo = cross ?: it.crosswindInfo,
                    incomingWeather = incoming ?: it.incomingWeather,
                    surveillanceCameras = cameras,
                    roadIncidents = incidents,
                    cameraAvoidanceNote = avoidanceNote ?: it.cameraAvoidanceNote,
                    lastAutoAlert = extraAlerts.firstOrNull() ?: it.lastAutoAlert,
                )
            }

            val usedOffline = weatherMap.isEmpty()
            recomputeOptimization(offline = usedOffline)

            storage.saveBundle(
                CachedTripBundle(
                    config = cfg,
                    route = route,
                    weatherBySample = cachedWeather,
                    alerts = cachedAlerts,
                    restStops = cachedStops,
                    cityRules = _uiState.value.cityRules,
                    cachedAtEpochMs = System.currentTimeMillis(),
                )
            )

            _uiState.update {
                it.copy(
                    isRefreshingTrip = false,
                    lastLiveSyncEpochMs = System.currentTimeMillis(),
                    statusBanner = if (usedOffline) {
                        "Using offline cached weather (${route.totalMiles.roundToInt()} mi route)"
                    } else {
                        "Live: ${route.originLabel} → ${route.destinationLabel} (${route.totalMiles.roundToInt()} mi)"
                    },
                )
            }
        }
    }

    private fun recomputeOptimization(offline: Boolean) {
        val route = cachedRoute ?: return
        val cfg = _uiState.value.config
        val snap = _uiState.value.telemetry
        val stateCode = _uiState.value.scannerLocation?.stateCode.orEmpty()

        val intel = optimizer.optimize(
            nowEpochSec = System.currentTimeMillis() / 1000L,
            telemetry = snap,
            route = route,
            weatherBySample = cachedWeather,
            alerts = cachedAlerts,
            restStops = cachedStops,
            cityRules = _uiState.value.cityRules,
            config = cfg,
            currentStateCode = stateCode,
            offlineCached = offline,
        )
        TripTrackingService.updateHeadline(intel.topRecommendation.headline)
        val announcements = if (_uiState.value.proactiveSpokenAlerts) {
            proactiveAlertEngine.evaluate(
                intel = intel,
                nowMs = System.currentTimeMillis(),
                includeScannerLawAlerts = BuildConfig.ENABLE_SCANNER_AND_COBRA,
            )
        } else {
            emptyList()
        }
        if (announcements.isNotEmpty()) {
            val combined = announcements.joinToString(" ")
            CarAlertNotifier.postAlert(getApplication(), "RoadPilot Co-Pilot Alert", combined, "route")
            if (_uiState.value.autoSpeak) {
                voiceController.speak(combined)
            }
            val alertMsg = ChatMessage(
                id = "auto_${UUID.randomUUID().toString().take(8)}",
                isUser = false,
                text = "Auto-Alert: $combined",
                timestampEpochMs = System.currentTimeMillis(),
                toolCallsUsed = listOf("proactive_monitor"),
            )
            _uiState.update {
                it.copy(
                    intelligence = intel,
                    lastAutoAlert = combined,
                    chatMessages = it.chatMessages + alertMsg,
                )
            }
        } else {
            _uiState.update { it.copy(intelligence = intel) }
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        storage.keepScreenOn = enabled
        _uiState.update { it.copy(keepScreenOn = enabled) }
    }

    fun setProactiveSpokenAlerts(enabled: Boolean) {
        storage.proactiveSpokenAlerts = enabled
        _uiState.update { it.copy(proactiveSpokenAlerts = enabled) }
    }

    fun dismissLastAutoAlert() {
        _uiState.update { it.copy(lastAutoAlert = null) }
    }

    fun setVoiceEnabled(enabled: Boolean) {
        storage.autoSpeakGuidance = enabled
        _uiState.update { it.copy(autoSpeak = enabled) }
        if (!enabled) {
            voiceController.stopSpeaking()
        }
    }

    fun speakIfVoiceEnabled(text: String) {
        if (_uiState.value.autoSpeak) {
            voiceController.speak(text)
        }
    }

    fun selectScenario(scenarioId: String) {
        _uiState.update { it.copy(selectedScenarioId = scenarioId) }
    }

    fun getSelectedScenarioTimeline(): List<com.roadpilot.us.domain.model.TimelinePointEvaluation> {
        val intel = _uiState.value.intelligence ?: return emptyList()
        val chosen = intel.scenarios.firstOrNull { it.id == _uiState.value.selectedScenarioId } ?: return intel.timeline
        if (chosen.id == "keep_driving") return intel.timeline
        val currentMile = GeoUtils.nearestRouteMile(intel.telemetry.lat, intel.telemetry.lon, intel.route.samplePoints)
        return optimizer.evaluateTimeline(
            nowEpochSec = System.currentTimeMillis() / 1000L,
            currentMile = currentMile,
            cruiseMph = chosen.recommendedCruiseMph,
            route = intel.route,
            weatherBySample = cachedWeather,
            alerts = cachedAlerts,
            cityRules = _uiState.value.cityRules,
            config = _uiState.value.config,
            stopAtMile = chosen.stopTarget?.mileAlongRoute,
            waitSecondsAtStop = chosen.waitMinutes * 60L,
        )
    }

    fun simulateStopAt(stop: RestStop, hours: Int): OptimizationScenario? {
        val intel = _uiState.value.intelligence ?: return null
        val currentMile = GeoUtils.nearestRouteMile(intel.telemetry.lat, intel.telemetry.lon, intel.route.samplePoints)
        val nowSec = System.currentTimeMillis() / 1000L
        val cfg = _uiState.value.config
        val tl = optimizer.evaluateTimeline(
            nowEpochSec = nowSec,
            currentMile = currentMile,
            cruiseMph = cfg.preferredCruiseMph,
            route = intel.route,
            weatherBySample = cachedWeather,
            alerts = cachedAlerts,
            cityRules = _uiState.value.cityRules,
            config = cfg,
            stopAtMile = stop.mileAlongRoute,
            waitSecondsAtStop = hours * 3600L,
        )
        val arr = tl.lastOrNull()?.etaEpochSec ?: nowSec
        val targetSec = cfg.targetArrivalEpochMs / 1000L
        val slack = ((targetSec - arr) / 60L).toInt()
        val peak = tl.maxOfOrNull { it.stormSeverityScore } ?: 0
        val metro = tl.mapNotNull { it.metroStatus }.distinct().joinToString("; ")
        return OptimizationScenario(
            id = "preview_${stop.id}_$hours",
            type = com.roadpilot.us.domain.model.ScenarioType.SLEEP_AT_STOP,
            title = "Preview ${hours}h at ${stop.name}",
            headline = "Peak storm: $peak/100 • Slack: ${slack / 60}h ${kotlin.math.abs(slack % 60)}m",
            rationale = if (metro.isNotBlank()) "Metro windows: $metro" else "No flagged metro conflicts.",
            stopTarget = stop,
            waitMinutes = hours * 60,
            recommendedCruiseMph = cfg.preferredCruiseMph,
            projectedArrivalEpochSec = arr,
            slackMinutes = slack,
            peakStormScore = peak,
            hitsDeadline = slack >= 0,
        )
    }

    fun toggleCityRule(ruleId: String) {
        val updated = _uiState.value.cityRules.map {
            if (it.id == ruleId) it.copy(enabled = !it.enabled) else it
        }
        _uiState.update { it.copy(cityRules = updated) }
        recomputeOptimization(offline = false)
        saveRulesOnly()
    }

    fun upsertCityRule(
        cityName: String,
        startHour: Int,
        endHour: Int,
        winterOnly: Boolean,
        note: String,
    ) {
        viewModelScope.launch {
            val existing = _uiState.value.cityRules.firstOrNull {
                it.cityName.contains(cityName, ignoreCase = true)
            }
            val updatedList = if (existing != null) {
                _uiState.value.cityRules.map {
                    if (it.id == existing.id) {
                        it.copy(
                            preferredStartHour = startHour.coerceIn(0, 23),
                            preferredEndHour = endHour.coerceIn(0, 23),
                            winterOnly = winterOnly,
                            note = note,
                            enabled = true,
                        )
                    } else it
                }
            } else {
                val geo = routingClient.geocodeUsPlace(cityName)
                val latLon = geo?.latLon ?: LatLon(41.8781, -87.6298)
                _uiState.value.cityRules + CityTimingRule(
                    id = "custom_${UUID.randomUUID().toString().take(6)}",
                    cityName = cityName,
                    stateCode = "US",
                    lat = latLon.lat,
                    lon = latLon.lon,
                    preferredStartHour = startHour.coerceIn(0, 23),
                    preferredEndHour = endHour.coerceIn(0, 23),
                    winterOnly = winterOnly,
                    note = note,
                    enabled = true,
                )
            }
            _uiState.update { it.copy(cityRules = updatedList) }
            recomputeOptimization(offline = false)
            saveRulesOnly()
        }
    }

    private fun saveRulesOnly() {
        val route = cachedRoute
        storage.saveBundle(
            CachedTripBundle(
                config = _uiState.value.config,
                route = route,
                weatherBySample = cachedWeather,
                alerts = cachedAlerts,
                restStops = cachedStops,
                cityRules = _uiState.value.cityRules,
                cachedAtEpochMs = System.currentTimeMillis(),
            )
        )
    }

    fun toggleSimulation(enabled: Boolean) {
        simulationJob?.cancel()
        _uiState.update { it.copy(simulationRunning = enabled) }
        if (!enabled) {
            val snap = _uiState.value.telemetry.copy(isSimulated = false)
            TripTrackingService.publishSimulatedTelemetry(snap)
            return
        }

        simulationJob = viewModelScope.launch {
            while (isActive) {
                val route = cachedRoute
                if (route != null && route.samplePoints.size >= 2) {
                    val speed = _uiState.value.simSpeedMph.toDouble()
                    // Advance ~3 miles every 2 seconds so driver can preview full route progression smoothly
                    simMile = (simMile + 3.0) % route.totalMiles.coerceAtLeast(10.0)
                    val pt = route.samplePoints.minByOrNull { kotlin.math.abs(it.cumulativeMiles - simMile) }
                        ?: route.samplePoints.first()
                    val nextPt = route.samplePoints.getOrNull(pt.index + 1) ?: pt
                    val bearing = if (nextPt != pt) GeoUtils.bearingDegrees(pt.lat, pt.lon, nextPt.lat, nextPt.lon) else 90.0
                    val snap = TelemetrySnapshot(
                        lat = pt.lat,
                        lon = pt.lon,
                        speedMph = speed,
                        bearingDeg = bearing,
                        cardinalHeading = GeoUtils.cardinalHeading(bearing),
                        altitudeFt = 850.0,
                        accuracyMeters = 5f,
                        timestampEpochMs = System.currentTimeMillis(),
                        isSimulated = true,
                    )
                    TripTrackingService.publishSimulatedTelemetry(snap)
                }
                delay(2000L)
            }
        }
    }

    fun refreshNearbyScanners() {
        if (!BuildConfig.ENABLE_SCANNER_AND_COBRA) return
        viewModelScope.launch {
            val snap = _uiState.value.telemetry
            val systems = scannerClient.findNearbySystems(snap.lat, snap.lon)
            val locCtx = weatherClient.lookupNwsLocationContext(snap.lat, snap.lon)
            val first = systems.firstOrNull()
            val calls = if (first != null) scannerClient.fetchRecentCalls(first.shortName) else emptyList()
            _uiState.update {
                it.copy(
                    scannerSystems = systems,
                    selectedScannerSystem = first,
                    scannerCalls = calls,
                    scannerLocation = locCtx ?: it.scannerLocation,
                )
            }
        }
    }

    fun selectScannerSystem(system: ScannerSystem) {
        if (!BuildConfig.ENABLE_SCANNER_AND_COBRA) return
        viewModelScope.launch {
            val calls = scannerClient.fetchRecentCalls(system.shortName)
            _uiState.update { it.copy(selectedScannerSystem = system, scannerCalls = calls) }
        }
    }

    fun playScannerCall(call: ScannerCall) {
        if (!BuildConfig.ENABLE_SCANNER_AND_COBRA) return
        val state = _uiState.value.scannerLocation?.stateCode.orEmpty()
        if (_uiState.value.autoMuteRestrictedScanner && UsRoadKnowledge.scannerLawWarningForState(state) != null) {
            _uiState.update { it.copy(statusBanner = "Scanner muted in $state (restricted vehicle scanner law).") }
            return
        }
        scannerPlayer.playCall(call)
    }

    fun sendCopilotQuery(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = clean,
            timestampEpochMs = System.currentTimeMillis(),
        )
        _uiState.update {
            it.copy(
                chatMessages = it.chatMessages + userMsg,
                isCopilotThinking = true,
            )
        }

        viewModelScope.launch {
            val reply = geminiClient.ask(
                apiKey = _uiState.value.geminiApiKey,
                model = _uiState.value.geminiModel,
                userMessage = clean,
                previousInteractionId = lastInteractionId,
                toolHandler = buildToolHandler(),
                currentIntel = _uiState.value.intelligence,
            )
            lastInteractionId = reply.interactionId
            val aiMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = reply.text,
                timestampEpochMs = System.currentTimeMillis(),
                toolCallsUsed = reply.toolsUsed,
            )
            _uiState.update {
                it.copy(
                    chatMessages = it.chatMessages + aiMsg,
                    isCopilotThinking = false,
                )
            }
            if (_uiState.value.autoSpeak) {
                voiceController.speak(reply.text)
            }
        }
    }

    fun startVoiceCopilot() {
        voiceController.startListening(
            onResult = { spoken -> sendCopilotQuery(spoken) },
            onError = { err -> _uiState.update { it.copy(statusBanner = err) } },
        )
    }

    fun updateGeminiSettings(apiKey: String, model: String, autoSpeak: Boolean, autoMuteScanner: Boolean) {
        storage.geminiApiKey = apiKey
        storage.geminiModel = model
        storage.autoSpeakGuidance = autoSpeak
        storage.autoMuteRestrictedScanner = autoMuteScanner
        _uiState.update {
            it.copy(
                geminiApiKey = apiKey.trim(),
                geminiModel = model,
                autoSpeak = autoSpeak,
                autoMuteRestrictedScanner = autoMuteScanner,
            )
        }
    }

    private fun buildToolHandler(): CopilotToolHandler = object : CopilotToolHandler {
        override fun getLiveTripStatus(): String {
            val st = _uiState.value
            val intel = st.intelligence
            if (intel == null) {
                val cur = st.currentWeather?.let { "Current weather: ${it.tempF.roundToInt()}F ${it.conditionLabel}, wind ${it.windMph.roundToInt()} gust ${it.windGustMph.roundToInt()} mph. " } ?: ""
                val inc = st.incomingWeather?.headline ?: "Free-Drive Mode active."
                return "Free-Drive Mode at ${st.telemetry.speedMph.roundToInt()} mph ${st.telemetry.cardinalHeading}. $cur$inc"
            }
            val top = intel.topRecommendation
            return buildString {
                append("Speed: ${intel.telemetry.speedMph.roundToInt()} mph ${intel.telemetry.cardinalHeading}. ")
                append("Route: ${intel.route.originLabel} to ${intel.route.destinationLabel} (${intel.route.totalMiles.roundToInt()} mi total). ")
                append("Top Recommendation: ${top.headline} ${top.rationale} ")
                if (intel.activeAlerts.isNotEmpty()) {
                    append("NWS Alerts: ${intel.activeAlerts.joinToString("; ") { it.headline }}. ")
                }
                if (intel.fuelWarnings.isNotEmpty()) {
                    append("Fuel Warnings: ${intel.fuelWarnings.joinToString("; ")}. ")
                }
                if (intel.mountainPassWarnings.isNotEmpty()) {
                    append("Passes/Wind: ${intel.mountainPassWarnings.joinToString("; ")}. ")
                }
                if (BuildConfig.ENABLE_SCANNER_AND_COBRA) {
                    intel.scannerLawWarning?.let { append("Scanner Law: $it") }
                }
            }
        }

        override fun getWeatherAndStormForecast(): String {
            val st = _uiState.value
            val intel = st.intelligence
            if (intel == null) {
                val inc = st.incomingWeather ?: return "No incoming weather fetched yet."
                return inc.headline + " | " + (inc.nextHoursAtTruck + inc.aheadPoints).joinToString(" | ") {
                    "${it.label}: ${it.tempF.roundToInt()}F ${it.conditionLabel}, gust ${it.windGustMph.roundToInt()}mph, risk ${it.stormSeverityScore}/100"
                }
            }
            return intel.timeline.take(14).joinToString(" | ") { pt ->
                val temp = pt.weatherSlot?.tempF?.roundToInt()?.toString() ?: "?"
                val gust = pt.weatherSlot?.windGustMph?.roundToInt()?.toString() ?: "?"
                val metro = pt.metroStatus?.let { " [$it]" } ?: ""
                "Mi ${pt.samplePoint.cumulativeMiles.roundToInt()} @ ${pt.localTimeFormatted} ${pt.timeZoneAbbr}: ${temp}F, gust ${gust}mph, risk ${pt.stormSeverityScore}/100 (${pt.hazardTags.joinToString().ifBlank { "clear" }})$metro"
            }
        }

        override fun optimizeStopAndSleepPlan(desiredSleepHours: Int?, maxMilesAhead: Int?): String {
            val intel = _uiState.value.intelligence ?: return "No trip optimization available."
            val filtered = if (desiredSleepHours != null) {
                val targetMin = desiredSleepHours * 60
                intel.scenarios.sortedBy { kotlin.math.abs(it.waitMinutes - targetMin) }
            } else {
                intel.scenarios
            }
            return filtered.take(5).joinToString(" || ") { s ->
                val stopNote = s.stopTarget?.let { "Stop=${it.name} (${it.overnightRule.summary})" } ?: "No stop"
                "${s.title}: ${s.headline} ${s.rationale} [$stopNote]"
            }
        }

        override fun setCityTimingRule(
            cityName: String,
            preferredStartHour: Int,
            preferredEndHour: Int,
            winterOnly: Boolean,
            note: String,
        ): String {
            upsertCityRule(cityName, preferredStartHour, preferredEndHour, winterOnly, note)
            return "Updated city timing rule for $cityName: preferred ${preferredStartHour}:00-${preferredEndHour}:00 (winterOnly=$winterOnly)."
        }

        override fun findRestAreas(maxMilesAhead: Int?, overnightOnly: Boolean?): String {
            val st = _uiState.value
            val sourceStops = st.intelligence?.upcomingStops ?: st.freeDriveStops
            if (sourceStops.isEmpty()) return "No rest stops loaded yet."
            val limitMi = maxMilesAhead?.toDouble() ?: 200.0
            val stops = sourceStops
                .filter { it.distanceAheadMiles <= limitMi }
                .filter { if (overnightOnly == true) it.overnightRule.status != OvernightStatus.PROHIBITED else true }
                .take(8)
            if (stops.isEmpty()) return "No matching stops within ${limitMi.toInt()} miles."
            return stops.joinToString(" | ") {
                "${it.name} (${it.type.name}) in ${it.distanceAheadMiles.roundToInt()} mi — ${it.overnightRule.summary}"
            }
        }

        override fun getNearbyScannerFeeds(): String {
            if (!BuildConfig.ENABLE_SCANNER_AND_COBRA) {
                return "Police scanner integration is disabled in the Phone edition."
            }
            val state = _uiState.value
            return formatScannerSummaryForAi(
                systems = state.scannerSystems,
                calls = state.scannerCalls,
                lawWarning = state.intelligence?.scannerLawWarning,
            )
        }
    }

    override fun onCleared() {
        RoadPilotCarStateStore.onRefreshRequested = null
        RoadPilotCarStateStore.onToggleAvoidCameras = null
        RoadPilotCarStateStore.onResetFuelFull = null
        TripTrackingService.onStoppedFromNotification = null
        stopBackgroundLoops()
        simulationJob?.cancel()
        if (!_uiState.value.continuousAutoSync) {
            TripTrackingService.stop(getApplication())
        }
        voiceController.release()
        scannerPlayer.release()
        if (BuildConfig.ENABLE_SCANNER_AND_COBRA) {
            cobraBleMonitor.disconnect()
        }
        super.onCleared()
    }
}
