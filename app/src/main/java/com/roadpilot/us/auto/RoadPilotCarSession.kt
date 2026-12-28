package com.roadpilot.us.auto

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.roadpilot.us.data.local.LocalStorage
import com.roadpilot.us.data.network.CameraClient
import com.roadpilot.us.data.network.FuelClient
import com.roadpilot.us.data.network.RestAreaClient
import com.roadpilot.us.data.network.RoadIncidentClient
import com.roadpilot.us.data.network.WeatherClient
import com.roadpilot.us.domain.util.CrosswindCalculator
import com.roadpilot.us.location.TripTrackingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Manages the Android Auto session lifecycle and standalone background data sync
 * when the phone UI / MainViewModel isn't actively foregrounded.
 */
class RoadPilotCarSession : Session() {

    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var startedTrackingForSession = false

    override fun onCreateScreen(intent: Intent): Screen {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                sessionScope.cancel()
                if (startedTrackingForSession && !LocalStorage(carContext).continuousAutoSync) {
                    runCatching { TripTrackingService.stop(carContext) }
                }
            }
        })

        val fine = ContextCompat.checkSelfPermission(
            carContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            carContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (fine || coarse) {
            startedTrackingForSession = true
            runCatching { TripTrackingService.start(carContext) }
        }

        triggerSync()

        return RoadPilotCarHomeScreen(
            carContext = carContext,
            scope = sessionScope,
            onManualSync = { triggerSync() },
            onToggleAvoidCameras = { toggleAvoidCameras() },
            onResetFuelFull = { resetFuelFull() },
        )
    }

    private fun triggerSync() {
        val vmRefresh = RoadPilotCarStateStore.onRefreshRequested
        if (vmRefresh != null) {
            vmRefresh.invoke()
            return
        }

        // Standalone fallback refresh if MainActivity / MainViewModel isn't alive yet
        sessionScope.launch {
            val storage = LocalStorage(carContext)
            val snap = TripTrackingService.telemetryFlow.value
            val prev = RoadPilotCarStateStore.uiState.value
            RoadPilotCarStateStore.publish(
                prev.copy(
                    telemetry = snap,
                    avoidCamerasMode = storage.avoidCamerasMode,
                    isRefreshingTrip = true,
                    statusBanner = "Android Auto syncing live data...",
                )
            )

            val weatherClient = WeatherClient()
            val restAreaClient = RestAreaClient()
            val fuelClient = FuelClient()
            val cameraClient = CameraClient()
            val roadIncidentClient = RoadIncidentClient()

            val locCtx = weatherClient.lookupNwsLocationContext(snap.lat, snap.lon)
            val stateHint = locCtx?.stateCode.orEmpty()
            val incoming = weatherClient.fetchCurrentAndIncomingWeather(snap.lat, snap.lon, snap.bearingDeg, snap.speedMph)
            val stops = restAreaClient.fetchStopsAheadFreeDrive(snap.lat, snap.lon, snap.bearingDeg, snap.speedMph, maxMilesAhead = 200.0)
            val fuel = fuelClient.fetchNearbyStations(snap.lat, snap.lon, stateHint)
            val cameras = cameraClient.fetchCamerasNearTruck(snap.lat, snap.lon, radiusMiles = 28.0)
            val incidents = roadIncidentClient.fetchLiveIncidents(
                lat = snap.lat,
                lon = snap.lon,
                stateCode = stateHint,
                tomTomApiKey = storage.tomTomApiKey,
            )
            val cw = incoming?.current
            val cross = cw?.let {
                CrosswindCalculator.calculate(it.windMph, it.windGustMph, it.windDirectionDeg, snap.bearingDeg)
            }

            val latest = RoadPilotCarStateStore.uiState.value
            RoadPilotCarStateStore.publish(
                latest.copy(
                    telemetry = snap,
                    scannerLocation = locCtx ?: latest.scannerLocation,
                    currentWeather = cw ?: latest.currentWeather,
                    crosswindInfo = cross ?: latest.crosswindInfo,
                    incomingWeather = incoming ?: latest.incomingWeather,
                    freeDriveStops = stops.ifEmpty { latest.freeDriveStops },
                    nearbyFuelStations = fuel.ifEmpty { latest.nearbyFuelStations },
                    surveillanceCameras = cameras,
                    roadIncidents = incidents,
                    avoidCamerasMode = storage.avoidCamerasMode,
                    config = latest.config.copy(currentFuelPercent = storage.autoFuelPercent),
                    isRefreshingTrip = false,
                    statusBanner = incoming?.headline ?: "Android Auto Live • ${stops.size} stops (200 mi)",
                )
            )
        }
    }

    private fun toggleAvoidCameras() {
        val vmToggle = RoadPilotCarStateStore.onToggleAvoidCameras
        if (vmToggle != null) {
            vmToggle.invoke()
            return
        }
        val storage = LocalStorage(carContext)
        val next = !storage.avoidCamerasMode
        storage.avoidCamerasMode = next
        val cur = RoadPilotCarStateStore.uiState.value
        RoadPilotCarStateStore.publish(cur.copy(avoidCamerasMode = next))
    }

    private fun resetFuelFull() {
        val vmReset = RoadPilotCarStateStore.onResetFuelFull
        if (vmReset != null) {
            vmReset.invoke()
            return
        }
        val storage = LocalStorage(carContext)
        storage.autoFuelPercent = 100.0
        val cur = RoadPilotCarStateStore.uiState.value
        RoadPilotCarStateStore.publish(
            cur.copy(config = cur.config.copy(currentFuelPercent = 100.0))
        )
    }
}
