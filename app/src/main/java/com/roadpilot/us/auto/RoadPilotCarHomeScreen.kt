package com.roadpilot.us.auto

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Main Android Auto home menu for RoadPilot US (capped at 6 rows per host limits).
 */
class RoadPilotCarHomeScreen(
    carContext: CarContext,
    private val scope: CoroutineScope,
    private val onManualSync: () -> Unit,
    private val onToggleAvoidCameras: () -> Unit,
    private val onResetFuelFull: () -> Unit,
) : Screen(carContext) {

    private var collectJob: Job? = null
    private var lastInvalidationMs: Long = 0L

    init {
        collectJob = scope.launch {
            RoadPilotCarStateStore.uiState.collect {
                val now = System.currentTimeMillis()
                if (now - lastInvalidationMs >= 2000L) {
                    lastInvalidationMs = now
                    invalidate()
                }
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                collectJob?.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val state = RoadPilotCarStateStore.uiState.value
        val intel = state.intelligence
        val snap = state.telemetry

        val weatherTitle = intel?.topRecommendation?.headline
            ?: state.incomingWeather?.headline
            ?: "Weather & Tactical Plan"
        val tempStr = state.currentWeather?.let { "${it.tempF.roundToInt()}°F ${it.conditionLabel}" } ?: "Syncing weather"
        val windStr = state.crosswindInfo?.summary ?: "Wind calm"
        val roadStr = state.currentRoadName.ifBlank { "${snap.speedMph.roundToInt()} mph ${snap.cardinalHeading}" }
        val fuelPct = state.config.currentFuelPercent.roundToInt()

        val closures = RoadPilotCarStateStore.buildPoiEntries(state, CarPoiMode.CLOSURES, maxItems = 6)
        val closureLine = closures.firstOrNull()?.let {
            "${it.title} (${it.distanceMiles.roundToInt()} mi): ${it.detailLine}"
        } ?: "No active road closures or incidents reported nearby"

        val cameras = RoadPilotCarStateStore.buildPoiEntries(state, CarPoiMode.CAMERAS, maxItems = 6)
        val camModeLabel = if (state.avoidCamerasMode) "ON" else "OFF"
        val camLine = cameras.firstOrNull()?.let {
            "Avoid Cams: $camModeLabel • Nearest: ${it.title} (${String.format("%.1f", it.distanceMiles)} mi)"
        } ?: "Avoid Cams: $camModeLabel • No nearby cameras loaded"

        val stops = RoadPilotCarStateStore.buildPoiEntries(state, CarPoiMode.STOPS, maxItems = 6)
        val stopCount = (intel?.upcomingStops?.ifEmpty { state.freeDriveStops } ?: state.freeDriveStops).size
        val stopLine = stops.firstOrNull()?.let {
            "${it.title} (${it.distanceMiles.roundToInt()} mi) • ${it.subtitle}"
        } ?: "Scanning rest areas & truck stops out to 200 mi"

        val fuels = RoadPilotCarStateStore.buildPoiEntries(state, CarPoiMode.FUEL, maxItems = 6)
        val fuelLine = fuels.firstOrNull()?.let {
            "${it.title} (${it.distanceMiles.roundToInt()} mi) • ${it.subtitle}"
        } ?: "Tank $fuelPct% • Tap to view nearby fuel & prices"

        val listBuilder = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle(weatherTitle)
                    .addText("$tempStr • $windStr • $roadStr • Tank $fuelPct%")
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(
                            CarWeatherDetailScreen(
                                carContext = carContext,
                                scope = scope,
                                onManualSync = onManualSync,
                                onResetFuelFull = onResetFuelFull,
                            )
                        )
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Road Closures & Incidents (${state.roadIncidents.size})")
                    .addText(closureLine)
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(CarPoiMapScreen(carContext, scope, CarPoiMode.CLOSURES, onManualSync))
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Flock / ALPR Cameras (${state.surveillanceCameras.size})")
                    .addText(camLine)
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(CarPoiMapScreen(carContext, scope, CarPoiMode.CAMERAS, onManualSync))
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Rest Areas & Stops 200 mi ($stopCount)")
                    .addText(stopLine)
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(CarPoiMapScreen(carContext, scope, CarPoiMode.STOPS, onManualSync))
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Nearby Fuel & Prices (${state.nearbyFuelStations.size})")
                    .addText(fuelLine)
                    .setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(CarPoiMapScreen(carContext, scope, CarPoiMode.FUEL, onManualSync))
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Avoid Cameras Mode: $camModeLabel")
                    .addText("Tap to toggle Flock / surveillance camera avoidance")
                    .setOnClickListener {
                        onToggleAvoidCameras()
                        invalidate()
                    }
                    .build()
            )

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle(if (state.isRefreshingTrip) "Syncing..." else "Sync")
                    .setOnClickListener {
                        onManualSync()
                        invalidate()
                    }
                    .build()
            )
            .build()

        return ListTemplate.Builder()
            .setTitle("RoadPilot US")
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStrip)
            .setSingleList(listBuilder.build())
            .build()
    }
}
