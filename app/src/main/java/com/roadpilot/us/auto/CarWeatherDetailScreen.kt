package com.roadpilot.us.auto

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import com.roadpilot.us.domain.util.DriveTimerTracker
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Android Auto live weather, crosswinds, tactical storm plan, NWS alerts, and fuel/drive timer view.
 */
class CarWeatherDetailScreen(
    carContext: CarContext,
    scope: CoroutineScope,
    private val onManualSync: () -> Unit,
    private val onResetFuelFull: () -> Unit,
) : Screen(carContext) {

    private var collectJob: Job? = null
    private var lastInvalidationMs: Long = 0L

    init {
        collectJob = scope.launch {
            RoadPilotCarStateStore.uiState.collect {
                val now = System.currentTimeMillis()
                if (now - lastInvalidationMs >= 2500L) {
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
        val top = intel?.topRecommendation

        val weatherText = state.currentWeather?.let {
            "${it.tempF.roundToInt()}°F ${it.conditionLabel} • ${state.crosswindInfo?.summary ?: "Wind ${it.windMph.roundToInt()} mph"}"
        } ?: "Weather syncing..."

        val planTitle = top?.headline ?: "Incoming Weather Outlook"
        val planText = top?.rationale
            ?: state.incomingWeather?.headline
            ?: "Free-Drive Mode — monitoring conditions ahead"

        val alerts = intel?.activeAlerts ?: state.incomingWeather?.alerts.orEmpty()
        val alertText = if (alerts.isEmpty()) {
            "No active NOAA / NWS weather alerts"
        } else {
            alerts.take(2).joinToString(" | ") { "${it.event}: ${it.headline}" }
        }

        val fuelPct = state.config.currentFuelPercent.roundToInt()
        val fuelMi = (state.config.vehicleRangeMiles * (state.config.currentFuelPercent / 100.0)).roundToInt()
        val roadLabel = state.currentRoadName.ifBlank { "Highway" }
        val gradeStr = String.format(Locale.US, "%.1f%% grade", snap.gradePercent)
        val rollStr = DriveTimerTracker.formatDuration(state.driveTimer.continuousDriveSeconds)
        val breakTag = if (state.driveTimer.breakRecommended) " • Break Due" else ""

        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle("Conditions & Crosswind")
                    .addText(weatherText)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle(planTitle)
                    .addText(planText)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("NWS Alerts (${alerts.size})")
                    .addText(alertText)
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("$roadLabel • ${snap.speedMph.roundToInt()} mph ${snap.cardinalHeading} ($gradeStr)")
                    .addText("Tank $fuelPct% (~$fuelMi mi) • Roll $rollStr$breakTag")
                    .build()
            )

        val recommendedStop = top?.stopTarget
        if (recommendedStop != null) {
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle("Nav to Pull-Off Stop")
                    .setBackgroundColor(CarColor.GREEN)
                    .setOnClickListener {
                        val navUri = Uri.parse(
                            String.format(
                                Locale.US,
                                "geo:0,0?q=%.6f,%.6f(%s)",
                                recommendedStop.lat,
                                recommendedStop.lon,
                                Uri.encode(recommendedStop.name),
                            )
                        )
                        runCatching { carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, navUri)) }
                    }
                    .build()
            )
        } else {
            paneBuilder.addAction(
                Action.Builder()
                    .setTitle(if (state.isRefreshingTrip) "Syncing..." else "Sync Live Data")
                    .setOnClickListener {
                        onManualSync()
                        invalidate()
                    }
                    .build()
            )
        }

        paneBuilder.addAction(
            Action.Builder()
                .setTitle("Filled Up (100%)")
                .setOnClickListener {
                    onResetFuelFull()
                    invalidate()
                }
                .build()
        )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle("Weather & Co-Pilot")
            .setHeaderAction(Action.BACK)
            .build()
    }
}
