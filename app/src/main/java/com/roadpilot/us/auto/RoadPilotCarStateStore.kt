package com.roadpilot.us.auto

import com.roadpilot.us.ui.RoadPilotUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class CarPoiMode {
    CLOSURES,
    CAMERAS,
    STOPS,
    FUEL,
}

data class CarPoiEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val detailLine: String,
    val lat: Double,
    val lon: Double,
    val distanceMiles: Double,
)

/**
 * Process-wide state bridge connecting MainViewModel (phone/tablet UI) and
 * RoadPilotCarAppService (Android Auto car screen).
 */
object RoadPilotCarStateStore {
    private val _uiState = MutableStateFlow(RoadPilotUiState())
    val uiState: StateFlow<RoadPilotUiState> = _uiState.asStateFlow()

    @Volatile
    var onRefreshRequested: (() -> Unit)? = null

    @Volatile
    var onToggleAvoidCameras: (() -> Unit)? = null

    @Volatile
    var onResetFuelFull: (() -> Unit)? = null

    fun publish(state: RoadPilotUiState) {
        _uiState.value = state
    }

    private fun isValidCoord(lat: Double, lon: Double): Boolean {
        return !lat.isNaN() && !lon.isNaN() &&
            lat in -90.0..90.0 && lon in -180.0..180.0 &&
            !(lat == 0.0 && lon == 0.0)
    }

    fun buildPoiEntries(
        state: RoadPilotUiState,
        mode: CarPoiMode,
        maxItems: Int = 6,
    ): List<CarPoiEntry> {
        val cap = maxItems.coerceIn(1, 6)
        return when (mode) {
            CarPoiMode.CLOSURES -> {
                state.roadIncidents
                    .asSequence()
                    .filter { isValidCoord(it.lat, it.lon) }
                    .sortedWith(compareByDescending<com.roadpilot.us.domain.model.RoadIncident> { it.isFullClosure }.thenBy { it.distanceMiles })
                    .take(cap)
                    .map { inc ->
                        val prefix = if (inc.isFullClosure) "CLOSED: " else ""
                        val road = inc.roadName.ifBlank { "Highway" }
                        CarPoiEntry(
                            id = inc.id,
                            title = "$prefix$road",
                            subtitle = inc.type.replace('_', ' '),
                            detailLine = inc.description.ifBlank { "Live DOT / traffic incident" },
                            lat = inc.lat,
                            lon = inc.lon,
                            distanceMiles = inc.distanceMiles.coerceAtLeast(0.1),
                        )
                    }
                    .toList()
            }
            CarPoiMode.CAMERAS -> {
                state.surveillanceCameras
                    .asSequence()
                    .filter { isValidCoord(it.lat, it.lon) }
                    .sortedBy { it.distanceMiles }
                    .take(cap)
                    .map { cam ->
                        CarPoiEntry(
                            id = cam.id,
                            title = cam.type.ifBlank { "Surveillance Camera" },
                            subtitle = cam.operatorName.ifBlank { "ALPR / Traffic Cam" },
                            detailLine = "Type: ${cam.type} • Operator: ${cam.operatorName.ifBlank { "Unknown" }}",
                            lat = cam.lat,
                            lon = cam.lon,
                            distanceMiles = cam.distanceMiles.coerceAtLeast(0.1),
                        )
                    }
                    .toList()
            }
            CarPoiMode.STOPS -> {
                val rawStops = state.intelligence?.upcomingStops?.ifEmpty { state.freeDriveStops }
                    ?: state.freeDriveStops
                rawStops
                    .asSequence()
                    .filter { isValidCoord(it.lat, it.lon) }
                    .sortedBy { it.distanceAheadMiles }
                    .take(cap)
                    .map { stop ->
                        val amenities = buildList {
                            if (stop.hasFuel) add("Fuel")
                            if (stop.hasFood) add("Food")
                            if (stop.hasShowers) add("Showers")
                        }.joinToString(", ").ifBlank { stop.type.name.replace('_', ' ') }
                        CarPoiEntry(
                            id = stop.id,
                            title = stop.name.ifBlank { "Rest Stop" },
                            subtitle = stop.overnightRule.summary.ifBlank { amenities },
                            detailLine = "${stop.type.name.replace('_', ' ')} ($amenities) • ${stop.overnightRule.summary}",
                            lat = stop.lat,
                            lon = stop.lon,
                            distanceMiles = stop.distanceAheadMiles.coerceAtLeast(0.1),
                        )
                    }
                    .toList()
            }
            CarPoiMode.FUEL -> {
                state.nearbyFuelStations
                    .asSequence()
                    .filter { isValidCoord(it.lat, it.lon) }
                    .sortedBy { it.distanceMiles }
                    .take(cap)
                    .map { st ->
                        val reg = String.format("$%.2f Reg", st.estRegularPrice)
                        val dsl = if (st.hasDiesel) String.format("$%.2f Dsl", st.estDieselPrice) else ""
                        val prices = listOf(reg, dsl).filter { it.isNotBlank() }.joinToString(" / ")
                        val addrSuffix = if (st.address.isNotBlank()) " • ${st.address}" else ""
                        CarPoiEntry(
                            id = st.id,
                            title = st.name.ifBlank { st.brand.ifBlank { "Fuel Station" } },
                            subtitle = prices,
                            detailLine = "${st.brand.ifBlank { st.name }} • $prices$addrSuffix",
                            lat = st.lat,
                            lon = st.lon,
                            distanceMiles = st.distanceMiles.coerceAtLeast(0.1),
                        )
                    }
                    .toList()
            }
        }
    }
}
