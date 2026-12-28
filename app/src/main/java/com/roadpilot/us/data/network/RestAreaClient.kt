package com.roadpilot.us.data.network

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.RoutePoint
import com.roadpilot.us.domain.model.StopType
import com.roadpilot.us.domain.util.GeoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.max

class RestAreaClient {

    data class RawStopCandidate(
        val id: String,
        val name: String,
        val brand: String,
        val stopType: StopType,
        val lat: Double,
        val lon: Double,
        val stateCode: String,
        val address: String,
    )

    suspend fun fetchStopsAhead(
        currentMile: Double,
        samplePoints: List<RoutePoint>,
        maxMilesAhead: Double = 200.0,
    ): List<RestStop> = withContext(Dispatchers.IO) {
        val corridor = samplePoints.filter {
            it.cumulativeMiles >= currentMile - 10.0 && it.cumulativeMiles <= currentMile + maxMilesAhead
        }.ifEmpty { samplePoints.take(8) }

        if (corridor.isEmpty()) return@withContext emptyList()

        val anchors = pickCorridorAnchors(corridor)
        val minLat = corridor.minOf { it.lat } - 0.30
        val maxLat = corridor.maxOf { it.lat } + 0.30
        val minLon = corridor.minOf { it.lon } - 0.35
        val maxLon = corridor.maxOf { it.lon } + 0.35

        val rawCandidates = fetchCombinedStops(anchors, minLat, minLon, maxLat, maxLon)

        val mapped = rawCandidates.mapNotNull { cand ->
            val nearestSample = samplePoints.minByOrNull { GeoUtils.milesBetween(cand.lat, cand.lon, it.lat, it.lon) }
                ?: return@mapNotNull null
            val offRouteDist = GeoUtils.milesBetween(cand.lat, cand.lon, nearestSample.lat, nearestSample.lon)
            if (offRouteDist > 12.0) return@mapNotNull null

            val mileAlong = nearestSample.cumulativeMiles
            val ahead = mileAlong - currentMile
            if (ahead < -2.0 || ahead > maxMilesAhead) return@mapNotNull null

            toRestStop(cand, mileAlong = mileAlong, aheadMiles = max(0.0, ahead))
        }

        val deduped = deduplicateStops(mapped)
        if (deduped.isEmpty()) {
            return@withContext synthesizeFallbackCorridorStops(currentMile, samplePoints)
        }
        deduped
    }

    /**
     * Free-Drive Mode (no route): queries rest areas & 24h truck stops out to 200 miles
     * either ahead along the truck's heading (when moving) or radially around the truck (when parked).
     */
    suspend fun fetchStopsAheadFreeDrive(
        lat: Double,
        lon: Double,
        bearingDeg: Double,
        speedMph: Double,
        maxMilesAhead: Double = 200.0,
    ): List<RestStop> = withContext(Dispatchers.IO) {
        val syntheticPoints = if (speedMph >= 5.0) {
            (0..8).map { step ->
                val miles = step * (maxMilesAhead / 8.0)
                val pt = if (step == 0) LatLon(lat, lon)
                else GeoUtils.destinationPoint(lat, lon, bearingDeg, miles)
                RoutePoint(
                    index = step,
                    lat = pt.lat,
                    lon = pt.lon,
                    cumulativeMiles = miles,
                    baselineDurationMinutes = miles / 65.0 * 60.0,
                    timeZoneId = GeoUtils.estimateUsTimeZone(pt.lat, pt.lon),
                )
            }
        } else {
            val pts = mutableListOf(
                RoutePoint(0, lat, lon, 0.0, 0.0, timeZoneId = GeoUtils.estimateUsTimeZone(lat, lon))
            )
            var idx = 1
            for (dir in listOf(0.0, 90.0, 180.0, 270.0)) {
                val p = GeoUtils.destinationPoint(lat, lon, dir, maxMilesAhead * 0.48)
                pts.add(RoutePoint(idx++, p.lat, p.lon, maxMilesAhead * 0.48, maxMilesAhead * 0.48, timeZoneId = GeoUtils.estimateUsTimeZone(p.lat, p.lon)))
            }
            pts
        }

        val anchors = if (speedMph >= 5.0) {
            listOf(
                syntheticPoints.getOrElse(1) { syntheticPoints.first() },
                syntheticPoints.getOrElse(4) { syntheticPoints.first() },
                syntheticPoints.getOrElse(7) { syntheticPoints.last() },
            )
        } else {
            syntheticPoints
        }

        val minLat = if (speedMph >= 5.0) syntheticPoints.minOf { it.lat } - 0.55 else lat - 2.90
        val maxLat = if (speedMph >= 5.0) syntheticPoints.maxOf { it.lat } + 0.55 else lat + 2.90
        val minLon = if (speedMph >= 5.0) syntheticPoints.minOf { it.lon } - 0.70 else lon - 3.60
        val maxLon = if (speedMph >= 5.0) syntheticPoints.maxOf { it.lon } + 0.70 else lon + 3.60

        val rawCandidates = fetchCombinedStops(anchors, minLat, minLon, maxLat, maxLon)

        val mapped = rawCandidates.mapNotNull { cand ->
            val dist = GeoUtils.milesBetween(lat, lon, cand.lat, cand.lon)
            if (dist > maxMilesAhead) return@mapNotNull null
            if (speedMph >= 5.0) {
                val nearestCorridor = syntheticPoints.minOf { GeoUtils.milesBetween(cand.lat, cand.lon, it.lat, it.lon) }
                if (nearestCorridor > 28.0) return@mapNotNull null
            }
            toRestStop(cand, mileAlong = dist, aheadMiles = dist)
        }

        deduplicateStops(mapped)
    }

    private suspend fun fetchCombinedStops(
        anchors: List<RoutePoint>,
        minLat: Double,
        minLon: Double,
        maxLat: Double,
        maxLon: Double,
    ): List<RawStopCandidate> = coroutineScope {
        val restAreaJobs = anchors.map { anchor ->
            async {
                fetchArcGisCategory(
                    category = "Rest Area",
                    lat = anchor.lat,
                    lon = anchor.lon,
                    minLat = minLat,
                    minLon = minLon,
                    maxLat = maxLat,
                    maxLon = maxLon,
                )
            }
        }

        val centerAnchor = anchors[anchors.size / 2]
        val truckBrands = listOf(
            "Love's Travel Stop" to "Love's",
            "Pilot Travel Center" to "Pilot",
            "Flying J Travel Center" to "Flying J",
            "TA Travel Center" to "TA",
            "Petro Stopping Center" to "Petro",
        )
        val truckJobs = truckBrands.map { (query, brandName) ->
            async {
                fetchArcGisSingleLine(
                    query = query,
                    brandName = brandName,
                    lat = centerAnchor.lat,
                    lon = centerAnchor.lon,
                    minLat = minLat,
                    minLon = minLon,
                    maxLat = maxLat,
                    maxLon = maxLon,
                )
            }
        }

        val arcGisResults = (restAreaJobs + truckJobs).awaitAll().flatten()
        if (arcGisResults.size >= 5) {
            return@coroutineScope arcGisResults
        }

        val nominatimResults = fetchNominatimRestAreas(minLat, minLon, maxLat, maxLon)
        arcGisResults + nominatimResults
    }

    private fun fetchArcGisCategory(
        category: String,
        lat: Double,
        lon: Double,
        minLat: Double,
        minLon: Double,
        maxLat: Double,
        maxLon: Double,
    ): List<RawStopCandidate> {
        val catEnc = URLEncoder.encode(category, StandardCharsets.UTF_8.toString())
        val url = String.format(
            Locale.US,
            "https://geocode.arcgis.com/arcgis/rest/services/World/GeocodeServer/findAddressCandidates?f=json&category=%s&location=%.6f,%.6f&searchExtent=%.4f,%.4f,%.4f,%.4f&maxLocations=30&outFields=PlaceName,Place_addr,RegionAbbr,Type,Distance",
            catEnc,
            lon, lat,
            minLon, minLat, maxLon, maxLat,
        )
        return executeGet(url) { body ->
            parseArcGisRestStopsJson(body, forcedType = StopType.STATE_REST_AREA, forcedBrand = "")
        }
    }

    private fun fetchArcGisSingleLine(
        query: String,
        brandName: String,
        lat: Double,
        lon: Double,
        minLat: Double,
        minLon: Double,
        maxLat: Double,
        maxLon: Double,
    ): List<RawStopCandidate> {
        val qEnc = URLEncoder.encode(query, StandardCharsets.UTF_8.toString())
        val url = String.format(
            Locale.US,
            "https://geocode.arcgis.com/arcgis/rest/services/World/GeocodeServer/findAddressCandidates?f=json&SingleLine=%s&location=%.6f,%.6f&searchExtent=%.4f,%.4f,%.4f,%.4f&maxLocations=20&outFields=PlaceName,Place_addr,RegionAbbr,Type,Distance",
            qEnc,
            lon, lat,
            minLon, minLat, maxLon, maxLat,
        )
        return executeGet(url) { body ->
            parseArcGisRestStopsJson(body, forcedType = StopType.TRUCK_STOP, forcedBrand = brandName)
        }
    }

    private fun fetchNominatimRestAreas(
        minLat: Double,
        minLon: Double,
        maxLat: Double,
        maxLon: Double,
    ): List<RawStopCandidate> {
        val url = String.format(
            Locale.US,
            "https://nominatim.openstreetmap.org/search?format=jsonv2&q=rest+area&viewbox=%.4f,%.4f,%.4f,%.4f&bounded=1&limit=30&addressdetails=1",
            minLon, maxLat, maxLon, minLat,
        )
        return executeGet(url) { body -> parseNominatimRestStopsJson(body) }
    }

    private inline fun executeGet(
        url: String,
        parser: (String) -> List<RawStopCandidate>,
    ): List<RawStopCandidate> {
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                parser(body)
            }
        }.getOrDefault(emptyList())
    }

    private fun pickCorridorAnchors(corridor: List<RoutePoint>): List<RoutePoint> {
        if (corridor.size <= 3) return corridor
        return listOf(
            corridor[corridor.size / 6],
            corridor[corridor.size / 2],
            corridor[(corridor.size * 5) / 6],
        ).distinctBy { "${it.lat}_${it.lon}" }
    }

    private fun toRestStop(
        cand: RawStopCandidate,
        mileAlong: Double,
        aheadMiles: Double,
    ): RestStop {
        val isTruckOrPlaza = cand.stopType == StopType.TRUCK_STOP || cand.stopType == StopType.TRAVEL_PLAZA
        val overnightRule = if (isTruckOrPlaza) {
            UsRoadKnowledge.overnightRuleForState(cand.stateCode).copy(
                summary = "24h Travel Center / Plaza: Generally welcomes overnight rest/sleep in designated parking.",
            )
        } else {
            UsRoadKnowledge.overnightRuleForState(cand.stateCode)
        }
        return RestStop(
            id = cand.id,
            name = cand.name,
            type = cand.stopType,
            brand = cand.brand,
            lat = cand.lat,
            lon = cand.lon,
            stateCode = cand.stateCode,
            mileAlongRoute = mileAlong,
            distanceAheadMiles = aheadMiles,
            hasFuel = isTruckOrPlaza,
            hasFood = isTruckOrPlaza,
            hasShowers = cand.stopType == StopType.TRUCK_STOP,
            overnightRule = overnightRule,
        )
    }

    private fun deduplicateStops(stops: List<RestStop>): List<RestStop> {
        val prioritized = stops.sortedWith(
            compareBy<RestStop> { it.distanceAheadMiles }
                .thenBy { if (it.type == StopType.TRUCK_STOP) 0 else if (it.type == StopType.TRAVEL_PLAZA) 1 else 2 }
                .thenByDescending { it.name.length }
        )
        val deduped = mutableListOf<RestStop>()
        for (stop in prioritized) {
            val existingIdx = deduped.indexOfFirst {
                GeoUtils.milesBetween(it.lat, it.lon, stop.lat, stop.lon) < 1.2
            }
            if (existingIdx < 0) {
                deduped.add(stop)
            } else {
                val existing = deduped[existingIdx]
                val stopBetter = (stop.type == StopType.TRUCK_STOP && existing.type != StopType.TRUCK_STOP) ||
                    (stop.type == existing.type && stop.name.length > existing.name.length + 6)
                if (stopBetter) {
                    deduped[existingIdx] = stop
                }
            }
        }
        return deduped.sortedBy { it.distanceAheadMiles }
    }

    fun synthesizeFallbackCorridorStops(currentMile: Double, samplePoints: List<RoutePoint>): List<RestStop> {
        return samplePoints
            .filter { it.cumulativeMiles > currentMile + 15.0 && it.cumulativeMiles <= currentMile + 260.0 }
            .filterIndexed { idx, _ -> idx % 2 == 0 }
            .take(5)
            .map { pt ->
                val state = UsRoadKnowledge.stateBoundsEstimate(pt.lat, pt.lon)
                val isTruck = pt.index % 2 == 0
                RestStop(
                    id = "est_${pt.index}",
                    name = if (isTruck) "Corridor Travel Plaza (~Mile ${pt.cumulativeMiles.toInt()})" else "Highway Rest Area (~Mile ${pt.cumulativeMiles.toInt()})",
                    type = if (isTruck) StopType.TRUCK_STOP else StopType.STATE_REST_AREA,
                    lat = pt.lat,
                    lon = pt.lon,
                    stateCode = state,
                    mileAlongRoute = pt.cumulativeMiles,
                    distanceAheadMiles = (pt.cumulativeMiles - currentMile).coerceAtLeast(1.0),
                    hasFuel = isTruck,
                    hasFood = isTruck,
                    hasShowers = isTruck,
                    overnightRule = UsRoadKnowledge.overnightRuleForState(state),
                )
            }
    }

    companion object {
        private val EXCLUDED_KEYWORDS = listOf(
            "corporate",
            "headquarters",
            "distribution",
            "power plant",
            "warehouse",
            "apartment",
        )

        private val TRUCK_STOP_KEYWORDS = listOf(
            "love's", "loves", "love travel", "pilot", "flying j", "ta travel",
            "travelcenters", "petro", "buc-ee", "sapp bros", "iowa 80",
        )

        private val PLAZA_KEYWORDS = listOf(
            "plaza", "service area", "travel oasis", "welcome center",
        )

        fun parseArcGisRestStopsJson(
            body: String,
            forcedType: StopType? = null,
            forcedBrand: String = "",
        ): List<RawStopCandidate> {
            if (body.isBlank()) return emptyList()
            val root = runCatching { HttpClientProvider.json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return emptyList()
            val candidates = root["candidates"]?.jsonArray ?: return emptyList()

            val out = mutableListOf<RawStopCandidate>()
            for ((idx, el) in candidates.withIndex()) {
                val obj = el.jsonObject
                val loc = obj["location"]?.jsonObject ?: continue
                val sLat = loc["y"]?.jsonPrimitive?.doubleOrNull ?: continue
                val sLon = loc["x"]?.jsonPrimitive?.doubleOrNull ?: continue
                if (sLat !in -90.0..90.0 || sLon !in -180.0..180.0 || (sLat == 0.0 && sLon == 0.0)) continue

                val attrs = obj["attributes"]?.jsonObject
                val rawName = attrs?.get("PlaceName")?.jsonPrimitive?.content.orEmpty()
                    .ifBlank { obj["address"]?.jsonPrimitive?.content.orEmpty() }
                    .ifBlank { if (forcedBrand.isNotBlank()) "$forcedBrand Travel Center" else "Highway Rest Area" }

                val lower = rawName.lowercase(Locale.US)
                if (EXCLUDED_KEYWORDS.any { lower.contains(it) }) continue

                val placeAddr = attrs?.get("Place_addr")?.jsonPrimitive?.content.orEmpty()
                val arcType = attrs?.get("Type")?.jsonPrimitive?.content.orEmpty()
                val region = attrs?.get("RegionAbbr")?.jsonPrimitive?.content.orEmpty()
                    .uppercase(Locale.US)
                    .takeIf { it.length == 2 }
                    ?: UsRoadKnowledge.stateBoundsEstimate(sLat, sLon)

                val stopType = when {
                    TRUCK_STOP_KEYWORDS.any { lower.contains(it) } || forcedType == StopType.TRUCK_STOP -> StopType.TRUCK_STOP
                    PLAZA_KEYWORDS.any { lower.contains(it) } -> StopType.TRAVEL_PLAZA
                    arcType.equals("Rest Area", ignoreCase = true) -> StopType.STATE_REST_AREA
                    else -> forcedType ?: StopType.STATE_REST_AREA
                }

                val inferredBrand = forcedBrand.ifBlank {
                    when {
                        lower.contains("love") -> "Love's"
                        lower.contains("flying j") -> "Flying J"
                        lower.contains("pilot") -> "Pilot"
                        lower.contains("petro") -> "Petro"
                        lower.contains("buc-ee") -> "Buc-ee's"
                        lower.contains("sapp bros") -> "Sapp Bros"
                        else -> ""
                    }
                }

                val cityFromAddr = run {
                    val parts = placeAddr.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    when {
                        parts.size >= 3 -> parts[parts.size - 3]
                        parts.isNotEmpty() -> parts.first()
                        else -> ""
                    }
                }
                val displayName = if (rawName.length < 10 && !lower.contains("rest") && !lower.contains("travel") && !lower.contains("pilot") && !lower.contains("love")) {
                    if (cityFromAddr.isNotBlank()) "$rawName Rest Area ($cityFromAddr, $region)" else "$rawName Rest Area"
                } else if (stopType == StopType.TRUCK_STOP && cityFromAddr.isNotBlank() && !rawName.contains(cityFromAddr, ignoreCase = true) && !rawName.contains("(")) {
                    "$rawName ($cityFromAddr, $region)"
                } else {
                    rawName
                }

                out.add(
                    RawStopCandidate(
                        id = String.format(Locale.US, "arcstop_%d_%.4f_%.4f", idx, sLat, sLon),
                        name = displayName,
                        brand = inferredBrand,
                        stopType = stopType,
                        lat = sLat,
                        lon = sLon,
                        stateCode = region,
                        address = placeAddr,
                    )
                )
            }
            return out
        }

        fun parseNominatimRestStopsJson(body: String): List<RawStopCandidate> {
            if (body.isBlank()) return emptyList()
            val arr = runCatching { HttpClientProvider.json.parseToJsonElement(body).jsonArray }.getOrNull()
                ?: return emptyList()

            val out = mutableListOf<RawStopCandidate>()
            for ((idx, el) in arr.withIndex()) {
                val obj = el.jsonObject
                val sLat = obj["lat"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: continue
                val sLon = obj["lon"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: continue
                if (sLat !in -90.0..90.0 || sLon !in -180.0..180.0 || (sLat == 0.0 && sLon == 0.0)) continue

                val addrObj = obj["address"]?.jsonObject
                val isoState = addrObj?.get("ISO3166-2-lvl4")?.jsonPrimitive?.content.orEmpty()
                    .removePrefix("US-")
                    .uppercase(Locale.US)
                    .takeIf { it.length == 2 }
                    ?: UsRoadKnowledge.stateBoundsEstimate(sLat, sLon)

                val road = addrObj?.get("road")?.jsonPrimitive?.content.orEmpty()
                val town = addrObj?.get("city")?.jsonPrimitive?.content
                    ?: addrObj?.get("town")?.jsonPrimitive?.content
                    ?: addrObj?.get("village")?.jsonPrimitive?.content
                    ?: addrObj?.get("county")?.jsonPrimitive?.content
                    ?: ""

                val rawName = obj["name"]?.jsonPrimitive?.content.orEmpty()
                    .ifBlank { addrObj?.get("highway")?.jsonPrimitive?.content.orEmpty() }
                    .ifBlank {
                        when {
                            road.isNotBlank() && town.isNotBlank() -> "$road Rest Area ($town, $isoState)"
                            road.isNotBlank() -> "$road Rest Area ($isoState)"
                            else -> "Interstate Rest Area ($isoState)"
                        }
                    }

                val lower = rawName.lowercase(Locale.US)
                val stopType = when {
                    TRUCK_STOP_KEYWORDS.any { lower.contains(it) } -> StopType.TRUCK_STOP
                    PLAZA_KEYWORDS.any { lower.contains(it) } -> StopType.TRAVEL_PLAZA
                    else -> StopType.STATE_REST_AREA
                }
                val osmId = obj["osm_id"]?.jsonPrimitive?.content ?: idx.toString()

                out.add(
                    RawStopCandidate(
                        id = "nomstop_$osmId",
                        name = rawName,
                        brand = "",
                        stopType = stopType,
                        lat = sLat,
                        lon = sLon,
                        stateCode = isoState,
                        address = listOf(road, town).filter { it.isNotBlank() }.joinToString(", "),
                    )
                )
            }
            return out
        }
    }
}
