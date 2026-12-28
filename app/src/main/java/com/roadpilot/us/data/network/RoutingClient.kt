package com.roadpilot.us.data.network

import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.NavStep
import com.roadpilot.us.domain.model.TripRoute
import com.roadpilot.us.domain.util.GeoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URLEncoder

data class GeocodeResult(
    val displayName: String,
    val latLon: LatLon,
)

class RoutingClient {

    suspend fun geocodeUsPlace(query: String): GeocodeResult? = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext null
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?format=json&countrycodes=us&limit=3&q=$encoded"
        val req = Request.Builder().url(url).get().build()

        runCatching {
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val arr = HttpClientProvider.json.parseToJsonElement(body).jsonArray
                val first = arr.firstOrNull()?.jsonObject ?: return@use null
                val lat = first["lat"]?.jsonPrimitive?.doubleOrNull ?: return@use null
                val lon = first["lon"]?.jsonPrimitive?.doubleOrNull ?: return@use null
                val name = first["display_name"]?.jsonPrimitive?.content ?: trimmed
                GeocodeResult(name.split(",").take(2).joinToString(", "), LatLon(lat, lon))
            }
        }.getOrNull()
    }

    suspend fun fetchDrivingRoute(
        originLabel: String,
        origin: LatLon,
        destinationLabel: String,
        destination: LatLon,
    ): Result<TripRoute> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://router.project-osrm.org/route/v1/driving/" +
                "${origin.lon},${origin.lat};${destination.lon},${destination.lat}" +
                "?overview=full&geometries=polyline6&steps=true"
            val req = Request.Builder().url(url).get().build()

            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("OSRM routing failed with HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val root = HttpClientProvider.json.parseToJsonElement(body).jsonObject
                val routes = root["routes"] as? JsonArray ?: error("Missing routes in OSRM response")
                val routeObj = routes.firstOrNull() as? JsonObject ?: error("No route found between points")

                val distanceMeters = routeObj["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val durationSeconds = routeObj["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val geometry = routeObj["geometry"]?.jsonPrimitive?.content.orEmpty()

                val decoded = GeoUtils.decodePolyline(geometry, precision = 6)
                    .ifEmpty { listOf(origin, destination) }

                val totalMiles = distanceMeters / 1609.344
                val totalMinutes = durationSeconds / 60.0
                val samples = GeoUtils.samplePolyline(decoded, totalMinutes, stepMiles = 40.0, maxSamples = 45)
                val navSteps = parseOsrmNavSteps(routeObj)

                TripRoute(
                    originLabel = originLabel,
                    destinationLabel = destinationLabel,
                    totalMiles = totalMiles,
                    totalBaselineMinutes = totalMinutes,
                    polylinePoints = decoded,
                    samplePoints = samples,
                    navSteps = navSteps,
                    fetchedAtEpochMs = System.currentTimeMillis(),
                )
            }
        }
    }

    suspend fun fetchDrivingRouteAlternatives(
        originLabel: String,
        origin: LatLon,
        destinationLabel: String,
        destination: LatLon,
    ): Result<List<TripRoute>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://router.project-osrm.org/route/v1/driving/" +
                "${origin.lon},${origin.lat};${destination.lon},${destination.lat}" +
                "?alternatives=3&overview=full&geometries=polyline6&steps=true"
            val req = Request.Builder().url(url).get().build()

            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("OSRM routing failed with HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty()
                val root = HttpClientProvider.json.parseToJsonElement(body).jsonObject
                val routes = root["routes"] as? JsonArray ?: error("Missing routes in OSRM response")
                routes.mapNotNull { el ->
                    val routeObj = el as? JsonObject ?: return@mapNotNull null
                    val distanceMeters = routeObj["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                    val durationSeconds = routeObj["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                    val geometry = routeObj["geometry"]?.jsonPrimitive?.content.orEmpty()
                    val decoded = GeoUtils.decodePolyline(geometry, precision = 6)
                        .ifEmpty { listOf(origin, destination) }
                    val totalMiles = distanceMeters / 1609.344
                    val totalMinutes = durationSeconds / 60.0
                    val samples = GeoUtils.samplePolyline(decoded, totalMinutes, stepMiles = 40.0, maxSamples = 45)
                    val navSteps = parseOsrmNavSteps(routeObj)
                    TripRoute(
                        originLabel = originLabel,
                        destinationLabel = destinationLabel,
                        totalMiles = totalMiles,
                        totalBaselineMinutes = totalMinutes,
                        polylinePoints = decoded,
                        samplePoints = samples,
                        navSteps = navSteps,
                        fetchedAtEpochMs = System.currentTimeMillis(),
                    )
                }.ifEmpty { error("No route alternatives returned") }
            }
        }
    }

    suspend fun reverseLookupCurrentRoad(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        val url = String.format(
            java.util.Locale.US,
            "https://nominatim.openstreetmap.org/reverse?format=json&zoom=16&lat=%.5f&lon=%.5f",
            lat,
            lon,
        )
        val req = Request.Builder().url(url).get().build()
        runCatching {
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val root = HttpClientProvider.json.parseToJsonElement(body).jsonObject
                val addr = root["address"]?.jsonObject
                val road = addr?.get("road")?.jsonPrimitive?.content
                    ?: addr?.get("highway")?.jsonPrimitive?.content
                    ?: root["name"]?.jsonPrimitive?.content
                val ref = addr?.get("ref")?.jsonPrimitive?.content
                when {
                    !ref.isNullOrBlank() && !road.isNullOrBlank() && !road.contains(ref) -> "$ref ($road)"
                    !road.isNullOrBlank() -> road
                    !ref.isNullOrBlank() -> ref
                    else -> null
                }
            }
        }.getOrNull()
    }

    companion object {
        fun parseOsrmNavSteps(routeObj: JsonObject): List<NavStep> {
            val out = mutableListOf<NavStep>()
            val legs = routeObj["legs"] as? JsonArray ?: return out
            var idx = 0
            for (legEl in legs) {
                val leg = legEl as? JsonObject ?: continue
                val steps = leg["steps"] as? JsonArray ?: continue
                for (stepEl in steps) {
                    val step = stepEl as? JsonObject ?: continue
                    val distMeters = step["distance"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                    val durSec = step["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                    val name = step["name"]?.jsonPrimitive?.content.orEmpty()
                    val ref = step["ref"]?.jsonPrimitive?.content.orEmpty()
                    val exits = step["exits"]?.jsonPrimitive?.content.orEmpty()

                    val maneuver = step["maneuver"]?.jsonObject ?: continue
                    val mType = maneuver["type"]?.jsonPrimitive?.content.orEmpty()
                    val modifier = maneuver["modifier"]?.jsonPrimitive?.content.orEmpty()
                    val loc = maneuver["location"] as? JsonArray
                    val lon = loc?.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: 0.0
                    val lat = loc?.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: 0.0

                    val roadLabel = when {
                        ref.isNotBlank() && name.isNotBlank() && !name.contains(ref) -> "$ref / $name"
                        ref.isNotBlank() -> ref
                        name.isNotBlank() -> name
                        else -> "road"
                    }
                    val exitNote = if (exits.isNotBlank()) " (Exit $exits)" else ""
                    val modText = modifier.replace("-", " ")

                    val instruction = when (mType) {
                        "depart" -> "Head ${modText.ifBlank { "forward" }} on $roadLabel"
                        "arrive" -> "Arrive at destination"
                        "turn" -> "Turn ${modText.ifBlank { "ahead" }} onto $roadLabel"
                        "on ramp", "off ramp" -> "Take ramp ${modText.ifBlank { "" }} onto $roadLabel$exitNote".replace("  ", " ")
                        "fork" -> "Keep ${modText.ifBlank { "right" }} at fork onto $roadLabel$exitNote"
                        "merge" -> "Merge ${modText.ifBlank { "" }} onto $roadLabel".replace("  ", " ")
                        "roundabout", "rotary" -> "Take roundabout onto $roadLabel"
                        "end of road" -> "At end of road, turn ${modText.ifBlank { "ahead" }} onto $roadLabel"
                        "new name", "continue" -> "Continue onto $roadLabel"
                        else -> "${mType.replaceFirstChar { it.uppercase() }} ${modText} onto $roadLabel".trim()
                    }

                    out.add(
                        NavStep(
                            index = idx++,
                            instruction = instruction,
                            roadName = roadLabel,
                            maneuverType = mType,
                            modifier = modifier,
                            distanceMiles = distMeters / 1609.344,
                            durationMinutes = durSec / 60.0,
                            lat = lat,
                            lon = lon,
                        )
                    )
                }
            }
            return out
        }
    }
}
