package com.roadpilot.us.data.network

import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.RoutePoint
import com.roadpilot.us.domain.model.SurveillanceCamera
import com.roadpilot.us.domain.util.GeoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.Request
import java.util.Locale

class CameraClient {

    suspend fun fetchCamerasNearTruck(
        lat: Double,
        lon: Double,
        radiusMiles: Double = 28.0,
    ): List<SurveillanceCamera> = withContext(Dispatchers.IO) {
        val deg = (radiusMiles / 69.0).coerceIn(0.15, 0.85)
        queryOverpassBoundingBox(
            minLat = lat - deg,
            minLon = lon - deg * 1.25,
            maxLat = lat + deg,
            maxLon = lon + deg * 1.25,
            refLat = lat,
            refLon = lon,
            maxMiles = radiusMiles,
        )
    }

    suspend fun fetchCamerasInCorridor(
        samplePoints: List<RoutePoint>,
        refLat: Double,
        refLon: Double,
    ): List<SurveillanceCamera> = withContext(Dispatchers.IO) {
        if (samplePoints.isEmpty()) return@withContext emptyList()
        val subset = samplePoints.take(14)
        val minLat = subset.minOf { it.lat } - 0.15
        val maxLat = subset.maxOf { it.lat } + 0.15
        val minLon = subset.minOf { it.lon } - 0.18
        val maxLon = subset.maxOf { it.lon } + 0.18
        queryOverpassBoundingBox(minLat, minLon, maxLat, maxLon, refLat, refLon, maxMiles = 350.0)
    }

    private fun queryOverpassBoundingBox(
        minLat: Double,
        minLon: Double,
        maxLat: Double,
        maxLon: Double,
        refLat: Double,
        refLon: Double,
        maxMiles: Double,
    ): List<SurveillanceCamera> {
        val query = String.format(
            Locale.US,
            """
            [out:json][timeout:12];
            (
              node["man_made"="surveillance"]["surveillance:type"="ALPR"](%.4f,%.4f,%.4f,%.4f);
              node["man_made"="surveillance"]["manufacturer"~"Flock",i](%.4f,%.4f,%.4f,%.4f);
              node["man_made"="surveillance"]["operator"~"Flock",i](%.4f,%.4f,%.4f,%.4f);
              node["highway"="speed_camera"](%.4f,%.4f,%.4f,%.4f);
              node["man_made"="surveillance"]["surveillance:zone"~"traffic|road|highway",i](%.4f,%.4f,%.4f,%.4f);
            );
            out 150;
            """.trimIndent(),
            minLat, minLon, maxLat, maxLon,
            minLat, minLon, maxLat, maxLon,
            minLat, minLon, maxLat, maxLon,
            minLat, minLon, maxLat, maxLon,
            minLat, minLon, maxLat, maxLon,
        )

        val req = Request.Builder()
            .url("https://overpass-api.de/api/interpreter")
            .post(FormBody.Builder().add("data", query).build())
            .build()

        val found = linkedMapOf<String, SurveillanceCamera>()
        runCatching {
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val body = resp.body?.string().orEmpty()
                val root = HttpClientProvider.json.parseToJsonElement(body).jsonObject
                val elements = root["elements"]?.jsonArray ?: return@use
                for (el in elements) {
                    val obj = el.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.content ?: continue
                    val lat = obj["lat"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val lon = obj["lon"]?.jsonPrimitive?.doubleOrNull ?: continue
                    val tags = obj["tags"]?.jsonObject ?: continue

                    val dist = GeoUtils.milesBetween(refLat, refLon, lat, lon)
                    if (dist > maxMiles) continue

                    val manufacturer = tags["manufacturer"]?.jsonPrimitive?.content.orEmpty()
                    val operatorName = tags["operator"]?.jsonPrimitive?.content.orEmpty()
                    val survType = tags["surveillance:type"]?.jsonPrimitive?.content.orEmpty()
                    val highwayTag = tags["highway"]?.jsonPrimitive?.content.orEmpty()
                    val direction = tags["camera:direction"]?.jsonPrimitive?.content
                        ?: tags["direction"]?.jsonPrimitive?.content.orEmpty()

                    val label = when {
                        manufacturer.contains("Flock", true) || operatorName.contains("Flock", true) -> "Flock Safety ALPR"
                        survType.equals("ALPR", true) -> "ALPR Camera"
                        highwayTag == "speed_camera" -> "Speed / Red-Light Cam"
                        else -> "Traffic Surveillance Cam"
                    }

                    found[id] = SurveillanceCamera(
                        id = "cam_$id",
                        type = label,
                        operatorName = manufacturer.ifBlank { operatorName }.ifBlank { "Public/DOT" },
                        direction = direction,
                        lat = lat,
                        lon = lon,
                        distanceMiles = dist,
                    )
                }
            }
        }
        return found.values.sortedBy { it.distanceMiles }.take(80)
    }

    companion object {
        fun countCamerasNearPolyline(
            cameras: List<SurveillanceCamera>,
            polyline: List<LatLon>,
            thresholdMiles: Double = 0.35,
        ): Int {
            if (cameras.isEmpty() || polyline.isEmpty()) return 0
            if (polyline.size == 1) {
                return cameras.count { GeoUtils.milesBetween(it.lat, it.lon, polyline[0].lat, polyline[0].lon) <= thresholdMiles }
            }
            val step = (polyline.size / 180).coerceAtLeast(1)
            val sampled = polyline.filterIndexed { idx, _ -> idx % step == 0 || idx == polyline.lastIndex }
            return cameras.count { cam ->
                var minDist = Double.MAX_VALUE
                for (i in 0 until sampled.lastIndex) {
                    val d = pointToSegmentMiles(cam.lat, cam.lon, sampled[i], sampled[i + 1])
                    if (d < minDist) minDist = d
                    if (minDist <= thresholdMiles) break
                }
                minDist <= thresholdMiles
            }
        }

        private fun pointToSegmentMiles(pLat: Double, pLon: Double, a: LatLon, b: LatLon): Double {
            val cosLat = kotlin.math.cos(Math.toRadians((a.lat + b.lat) * 0.5))
            val ax = a.lon * cosLat
            val ay = a.lat
            val bx = b.lon * cosLat
            val by = b.lat
            val px = pLon * cosLat
            val py = pLat
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq > 0.0) (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0.0, 1.0) else 0.0
            val projLon = (ax + t * dx) / cosLat
            val projLat = ay + t * dy
            return GeoUtils.milesBetween(pLat, pLon, projLat, projLon)
        }
    }
}
