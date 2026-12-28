package com.roadpilot.us.auto

import android.Manifest
import android.content.pm.PackageManager
import android.text.SpannableString
import android.text.Spanned
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarLocation
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Displays nearby road closures, Flock/ALPR cameras, 200-mi rest stops, or fuel stations
 * on Android Auto's PlaceListMapTemplate with pins and one-tap navigation handoff.
 */
class CarPoiMapScreen(
    carContext: CarContext,
    scope: CoroutineScope,
    private val mode: CarPoiMode,
    private val onManualSync: () -> Unit,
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
        val constraintMgr = carContext.getCarService(ConstraintManager::class.java)
        val hostLimit = runCatching {
            constraintMgr.getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)
        }.getOrDefault(6).coerceIn(1, 6)

        val entries = RoadPilotCarStateStore.buildPoiEntries(state, mode, maxItems = hostLimit)
        val itemListBuilder = ItemList.Builder()

        val markerColor = when (mode) {
            CarPoiMode.CLOSURES -> CarColor.RED
            CarPoiMode.CAMERAS -> CarColor.YELLOW
            CarPoiMode.STOPS -> CarColor.GREEN
            CarPoiMode.FUEL -> CarColor.BLUE
        }

        if (entries.isEmpty()) {
            itemListBuilder.setNoItemsMessage("No items found nearby. Tap Sync to refresh.")
        } else {
            entries.forEach { entry ->
                val loc = CarLocation.create(entry.lat, entry.lon)
                val marker = PlaceMarker.Builder().setColor(markerColor).build()
                val place = Place.Builder(loc).setMarker(marker).build()

                val prefix = "  "
                val line = SpannableString("$prefix • ${entry.subtitle}")
                line.setSpan(
                    DistanceSpan.create(
                        Distance.create(entry.distanceMiles.coerceAtLeast(0.1), Distance.UNIT_MILES)
                    ),
                    0,
                    prefix.length,
                    Spanned.SPAN_INCLUSIVE_INCLUSIVE,
                )

                val row = Row.Builder()
                    .setTitle(entry.title)
                    .addText(line)
                    .setBrowsable(true)
                    .setMetadata(Metadata.Builder().setPlace(place).build())
                    .setOnClickListener {
                        screenManager.push(CarPlaceDetailScreen(carContext, entry))
                    }
                    .build()
                itemListBuilder.addItem(row)
            }
        }

        val hasLocPerm = ContextCompat.checkSelfPermission(
            carContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                carContext,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED

        val title = when (mode) {
            CarPoiMode.CLOSURES -> "Road Closures & Incidents"
            CarPoiMode.CAMERAS -> "Flock / ALPR Cameras"
            CarPoiMode.STOPS -> "Rest Areas & Stops (200 mi)"
            CarPoiMode.FUEL -> "Nearby Fuel & Prices"
        }

        return PlaceListMapTemplate.Builder()
            .setTitle(title)
            .setHeaderAction(Action.BACK)
            .setCurrentLocationEnabled(hasLocPerm)
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(
                        Action.Builder()
                            .setTitle("Sync")
                            .setOnClickListener {
                                onManualSync()
                                invalidate()
                            }
                            .build()
                    )
                    .build()
            )
            .setItemList(itemListBuilder.build())
            .build()
    }
}
