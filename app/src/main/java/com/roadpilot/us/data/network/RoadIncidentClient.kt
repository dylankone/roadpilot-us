package com.roadpilot.us.data.network

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.RoadIncident
import com.roadpilot.us.domain.model.RoutePoint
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
import java.util.Locale

class RoadIncidentClient {

    private var cachedRegistryByState: Map<String, String> = emptyMap()
    private var registryFetchedAtMs: Long = 0L

    suspend fun fetchLiveIncidents(
        lat: Double,
        lon: Double,
        stateCode: String,
        routeSamples: List<RoutePoint> = emptyList(),
        tomTomApiKey: String = "",
    ): List<RoadIncident> = withContext(Dispatchers.IO) {
        val collected = linkedMapOf<String, RoadIncident>()

        // 1. Collect relevant states (current state + up to 2 upcoming states on route)
        val targetStates = buildList {
            if (stateCode.length == 2) add(stateCode.uppercase())
            else add(UsRoadKnowledge.stateBoundsEstimate(lat, lon))
            routeSamples.take(15).forEach { pt ->
                add(UsRoadKnowledge.stateBoundsEstimate(pt.lat, pt.lon))
            }
        }.distinct().take(3)

        val registry = getWzdxRegistryByState()
        for (st in targetStates) {
            val feedUrl = registry[st] ?: continue
            runCatching {
                val req = Request.Builder().url(feedUrl).get().build()
                HttpClientProvider.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    if (body.length > 6_000_000) return@use // Guard against oversized state dumps
                    parseWzdxGeoJson(
                        jsonText = body,
                        stateCode = st,
                        refLat = lat,
                        refLon = lon,
                        maxMiles = if (routeSamples.isNotEmpty()) 250.0 else 110.0,
                    ).forEach { inc ->
                        collected[inc.id] = inc
                    }
                }
            }
        }

        // 2. Optional TomTom Traffic Incidents API v5 (free tier 2,500 req/day across all 50 states if user adds key)
        val cleanTomTom = tomTomApiKey.trim()
        if (cleanTomTom.isNotBlank()) {
            fetchTomTomIncidents(lat, lon, stateCode, cleanTomTom).forEach { inc ->
                collected[inc.id] = inc
            }
        }

        // Prioritize full road closures first, then by distance
        collected.values
            .sortedWith(compareByDescending<RoadIncident> { it.isFullClosure }.thenBy { it.distanceMiles })
            .take(40)
    }

    private fun getWzdxRegistryByState(): Map<String, String> {
        val now = System.currentTimeMillis()
        if (cachedRegistryByState.isNotEmpty() && (now - registryFetchedAtMs) < 6L * 3600L * 1000L) {
            return cachedRegistryByState
        }

        val url = "https://data.transportation.gov/resource/69qe-yiui.json?active=true&needapikey=false&\$limit=150"
        val map = mutableMapOf<String, String>()
        runCatching {
            val req = Request.Builder().url(url).get().build()
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val body = resp.body?.string().orEmpty()
                val arr = HttpClientProvider.json.parseToJsonElement(body).jsonArray
                for (el in arr) {
                    val obj = el.jsonObject
                    val stateRaw = obj["state"]?.jsonPrimitive?.content.orEmpty().trim().lowercase()
                    val feedUrl = obj["url"]?.jsonObject?.get("url")?.jsonPrimitive?.content.orEmpty()
                    if (feedUrl.startsWith("https://")) {
                        val code = stateNameToCode[stateRaw]
                        if (code != null && !map.containsKey(code)) {
                            map[code] = feedUrl
                        }
                    }
                }
            }
        }
        if (map.isNotEmpty()) {
            cachedRegistryByState = map
            registryFetchedAtMs = now
        }
        return cachedRegistryByState
    }

    private fun fetchTomTomIncidents(lat: Double, lon: Double, stateCode: String, apiKey: String): List<RoadIncident> {
        val deg = 0.72 // ~50 miles radius bbox
        val bbox = String.format(
            Locale.US,
            "%.4f,%.4f,%.4f,%.4f",
            lon - deg * 1.2,
            lat - deg,
            lon + deg * 1.2,
            lat + deg,
        )
        val url = "https://api.tomtom.com/traffic/services/5/incidentDetails" +
            "?key=$apiKey&bbox=$bbox" +
            "&fields={incidents{type,geometry{type,coordinates},properties{id,iconCategory,events{description,code},from,to,roadNumbers}}}" +
            "&language=en-US"

        val out = mutableListOf<RoadIncident>()
        runCatching {
            val req = Request.Builder().url(url).get().build()
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val body = resp.body?.string().orEmpty()
                val root = HttpClientProvider.json.parseToJsonElement(body).jsonObject
                val incidents = root["incidents"]?.jsonArray ?: return@use
                for (item in incidents) {
                    val obj = item.jsonObject
                    val geom = obj["geometry"]?.jsonObject ?: continue
                    val coords = extractFirstCoord(geom) ?: continue
                    val props = obj["properties"]?.jsonObject ?: continue
                    val id = props["id"]?.jsonPrimitive?.content ?: continue
                    val cat = props["iconCategory"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
                    val eventsArr = props["events"]?.jsonArray
                    val desc = eventsArr?.firstOrNull()?.jsonObject?.get("description")?.jsonPrimitive?.content ?: "Traffic Incident"
                    val roadNums = props["roadNumbers"]?.jsonArray?.joinToString("/") { it.jsonPrimitive.content }.orEmpty()
                    val from = props["from"]?.jsonPrimitive?.content.orEmpty()
                    val to = props["to"]?.jsonPrimitive?.content.orEmpty()

                    val isClosure = cat == 8 || desc.contains("closed", true) || desc.contains("closure", true)
                    val type = when {
                        isClosure -> "ROAD_CLOSURE"
                        cat == 1 -> "ACCIDENT"
                        cat == 9 -> "CONSTRUCTION"
                        else -> "LANE_CLOSURE"
                    }
                    val dist = GeoUtils.milesBetween(lat, lon, coords.first, coords.second)
                    val roadLabel = roadNums.ifBlank { from.ifBlank { "Highway" } }
                    val fullDesc = if (from.isNotBlank() && to.isNotBlank()) "$desc ($from → $to)" else desc

                    out.add(
                        RoadIncident(
                            id = "tt_$id",
                            type = type,
                            roadName = roadLabel,
                            description = fullDesc,
                            stateCode = stateCode,
                            lat = coords.first,
                            lon = coords.second,
                            distanceMiles = dist,
                            isFullClosure = isClosure,
                        )
                    )
                }
            }
        }
        return out
    }

    companion object {
        fun parseWzdxGeoJson(
            jsonText: String,
            stateCode: String,
            refLat: Double,
            refLon: Double,
            maxMiles: Double,
        ): List<RoadIncident> {
            val out = mutableListOf<RoadIncident>()
            runCatching {
                val root = HttpClientProvider.json.parseToJsonElement(jsonText).jsonObject
                val features = root["features"]?.jsonArray ?: return@runCatching
                for (feat in features) {
                    val obj = feat.jsonObject
                    val geom = obj["geometry"]?.jsonObject ?: continue
                    val coords = extractFirstCoord(geom) ?: continue
                    val dist = GeoUtils.milesBetween(refLat, refLon, coords.first, coords.second)
                    if (dist > maxMiles) continue

                    val props = obj["properties"]?.jsonObject ?: continue
                    val core = props["core_details"]?.jsonObject ?: props
                    val id = obj["id"]?.jsonPrimitive?.content
                        ?: core["event_id"]?.jsonPrimitive?.content
                        ?: "${stateCode}_${coords.first}_${coords.second}"

                    val roadNames = core["road_names"]?.jsonArray
                        ?.joinToString(", ") { it.jsonPrimitive.content }
                        .orEmpty()
                        .ifBlank { "Highway" }
                    val direction = core["direction"]?.jsonPrimitive?.content.orEmpty()
                    val desc = core["description"]?.jsonPrimitive?.content.orEmpty().take(220)
                    val vehicleImpact = props["vehicle_impact"]?.jsonPrimitive?.content.orEmpty()

                    val isFullClosure = vehicleImpact.equals("all-lanes-closed", true) ||
                        desc.contains("road closed", true) ||
                        desc.contains("full closure", true)
                    val type = when {
                        isFullClosure -> "ROAD_CLOSURE"
                        vehicleImpact.equals("some-lanes-closed", true) -> "LANE_CLOSURE"
                        else -> "CONSTRUCTION"
                    }

                    out.add(
                        RoadIncident(
                            id = "wz_$id",
                            type = type,
                            roadName = roadNames,
                            direction = direction,
                            description = desc.ifBlank { vehicleImpact.replace("-", " ") },
                            stateCode = stateCode,
                            lat = coords.first,
                            lon = coords.second,
                            distanceMiles = dist,
                            isFullClosure = isFullClosure,
                        )
                    )
                }
            }
            return out
        }

        private fun extractFirstCoord(geom: JsonObject): Pair<Double, Double>? {
            val gType = geom["type"]?.jsonPrimitive?.content.orEmpty()
            val coords = geom["coordinates"] as? JsonArray ?: return null
            return when (gType) {
                "Point" -> {
                    val lon = coords.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return null
                    val lat = coords.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return null
                    lat to lon
                }
                "LineString", "MultiPoint" -> {
                    val first = coords.firstOrNull() as? JsonArray ?: return null
                    val lon = first.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return null
                    val lat = first.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return null
                    lat to lon
                }
                "MultiLineString" -> {
                    val line = coords.firstOrNull() as? JsonArray ?: return null
                    val first = line.firstOrNull() as? JsonArray ?: return null
                    val lon = first.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return null
                    val lat = first.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return null
                    lat to lon
                }
                else -> null
            }
        }

        private val stateNameToCode = mapOf(
            "alabama" to "AL", "arizona" to "AZ", "arkansas" to "AR", "california" to "CA",
            "colorado" to "CO", "connecticut" to "CT", "delaware" to "DE", "florida" to "FL",
            "georgia" to "GA", "idaho" to "ID", "illinois" to "IL", "indiana" to "IN",
            "iowa" to "IA", "kansas" to "KS", "kentucky" to "KY", "louisiana" to "LA",
            "maine" to "ME", "maryland" to "MD", "massachusetts" to "MA", "michigan" to "MI",
            "minnesota" to "MN", "mississippi" to "MS", "missouri" to "MO", "montana" to "MT",
            "nebraska" to "NE", "nevada" to "NV", "new hampshire" to "NH", "new jersey" to "NJ",
            "new mexico" to "NM", "new york" to "NY", "north carolina" to "NC", "north dakota" to "ND",
            "ohio" to "OH", "oklahoma" to "OK", "oregon" to "OR", "pennsylvania" to "PA",
            "rhode island" to "RI", "south carolina" to "SC", "south dakota" to "SD", "tennessee" to "TN",
            "texas" to "TX", "utah" to "UT", "vermont" to "VT", "virginia" to "VA",
            "washington" to "WA", "west virginia" to "WV", "wisconsin" to "WI", "wyoming" to "WY",
        )
    }
}
