package com.roadpilot.us.data.network

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.CurrentTruckWeather
import com.roadpilot.us.domain.model.HourlyWeatherSlot
import com.roadpilot.us.domain.model.IncomingWeatherPoint
import com.roadpilot.us.domain.model.IncomingWeatherReport
import com.roadpilot.us.domain.model.NwsAlert
import com.roadpilot.us.domain.model.RoutePoint
import com.roadpilot.us.domain.model.ScannerLocationContext
import com.roadpilot.us.domain.model.WaypointWeather
import com.roadpilot.us.domain.util.GeoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class WeatherClient {

    suspend fun fetchRouteWeather(samplePoints: List<RoutePoint>): Map<Int, WaypointWeather> =
        withContext(Dispatchers.IO) {
            if (samplePoints.isEmpty()) return@withContext emptyMap()
            val result = mutableMapOf<Int, WaypointWeather>()

            // Batch up to 35 points per call so Open-Meteo URL stays clean
            samplePoints.chunked(35).forEach { chunk ->
                val lats = chunk.joinToString(",") { String.format(Locale.US, "%.4f", it.lat) }
                val lons = chunk.joinToString(",") { String.format(Locale.US, "%.4f", it.lon) }

                val url = "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$lats&longitude=$lons" +
                    "&hourly=temperature_2m,precipitation,rain,snowfall,weather_code,wind_speed_10m,wind_gusts_10m,visibility,freezing_level_height" +
                    "&daily=sunrise,sunset" +
                    "&temperature_unit=fahrenheit&wind_speed_unit=mph&precipitation_unit=inch" +
                    "&timeformat=unixtime&timezone=auto&forecast_days=3"

                val req = Request.Builder().url(url).get().build()
                runCatching {
                    HttpClientProvider.client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val body = resp.body?.string().orEmpty()
                        val parsed: JsonElement = HttpClientProvider.json.parseToJsonElement(body)
                        val items: List<JsonObject> = when (parsed) {
                            is JsonArray -> parsed.map { it.jsonObject }
                            is JsonObject -> listOf(parsed)
                            else -> emptyList()
                        }
                        items.forEachIndexed { idx, obj ->
                            val pt = chunk.getOrNull(idx) ?: return@forEachIndexed
                            parseOpenMeteoObject(pt, obj)?.let { ww ->
                                result[pt.index] = ww
                            }
                        }
                    }
                }
            }
            result
        }

    private fun parseOpenMeteoObject(pt: RoutePoint, obj: JsonObject): WaypointWeather? {
        val tzId = obj["timezone"]?.jsonPrimitive?.content ?: pt.timeZoneId
        val hourly = obj["hourly"]?.jsonObject ?: return null
        val times = hourly["time"]?.jsonArray ?: return null

        val temps = hourly["temperature_2m"]?.jsonArray
        val precips = hourly["precipitation"]?.jsonArray
        val rains = hourly["rain"]?.jsonArray
        val snows = hourly["snowfall"]?.jsonArray
        val codes = hourly["weather_code"]?.jsonArray
        val winds = hourly["wind_speed_10m"]?.jsonArray
        val gusts = hourly["wind_gusts_10m"]?.jsonArray
        val vis = hourly["visibility"]?.jsonArray
        val freeze = hourly["freezing_level_height"]?.jsonArray

        val daily = obj["daily"]?.jsonObject
        val sunriseSec = daily?.get("sunrise")?.jsonArray?.firstOrNull()?.jsonPrimitive?.longOrNull
        val sunsetSec = daily?.get("sunset")?.jsonArray?.firstOrNull()?.jsonPrimitive?.longOrNull

        val slots = mutableListOf<HourlyWeatherSlot>()
        for (i in times.indices) {
            val epoch = times[i].jsonPrimitive.longOrNull ?: continue
            val freezeMeters = freeze?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 3000.0
            slots.add(
                HourlyWeatherSlot(
                    epochSeconds = epoch,
                    tempF = temps?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 45.0,
                    precipInches = precips?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    rainInches = rains?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    snowInches = snows?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    weatherCode = codes?.getOrNull(i)?.jsonPrimitive?.intOrNull ?: 0,
                    windMph = winds?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    windGustMph = gusts?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                    visibilityMeters = vis?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 16000.0,
                    freezingLevelFt = freezeMeters * 3.28084,
                )
            )
        }
        return WaypointWeather(
            sampleIndex = pt.index,
            lat = pt.lat,
            lon = pt.lon,
            timeZoneId = tzId,
            sunriseEpochSec = sunriseSec,
            sunsetEpochSec = sunsetSec,
            hourlySlots = slots,
        )
    }

    suspend fun fetchNwsAlertsAlongRoute(samplePoints: List<RoutePoint>): List<NwsAlert> =
        withContext(Dispatchers.IO) {
            if (samplePoints.isEmpty()) return@withContext emptyList()
            val spreadIndices = buildList<RoutePoint> {
                val count = samplePoints.size
                val step = (count / 6).coerceAtLeast(1)
                var i = 0
                while (i < count) {
                    add(samplePoints[i])
                    i += step
                }
                if (lastOrNull()?.index != samplePoints.last().index) {
                    add(samplePoints.last())
                }
            }.distinctBy { it.index }.take(7)

            val byId = linkedMapOf<String, NwsAlert>()
            for (pt in spreadIndices) {
                val url = String.format(Locale.US, "https://api.weather.gov/alerts/active?point=%.4f,%.4f", pt.lat, pt.lon)
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/geo+json")
                    .get()
                    .build()
                runCatching {
                    HttpClientProvider.client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val body = resp.body?.string().orEmpty()
                        val root = HttpClientProvider.json.parseToJsonElement(body).jsonObject
                        val features = root["features"]?.jsonArray ?: return@use
                        for (feat in features) {
                            val fObj = feat.jsonObject
                            val id = fObj["id"]?.jsonPrimitive?.content ?: continue
                            val props = fObj["properties"]?.jsonObject ?: continue
                            val event = props["event"]?.jsonPrimitive?.content ?: "Weather Alert"
                            if (!byId.containsKey(id)) {
                                byId[id] = NwsAlert(
                                    id = id,
                                    event = event,
                                    severity = props["severity"]?.jsonPrimitive?.content ?: "Moderate",
                                    urgency = props["urgency"]?.jsonPrimitive?.content ?: "Expected",
                                    headline = props["headline"]?.jsonPrimitive?.content ?: event,
                                    description = (props["description"]?.jsonPrimitive?.content ?: "").take(450),
                                    areaDesc = props["areaDesc"]?.jsonPrimitive?.content ?: "",
                                    onsetIso = props["onset"]?.jsonPrimitive?.content ?: "",
                                    expiresIso = props["expires"]?.jsonPrimitive?.content ?: "",
                                    lat = pt.lat,
                                    lon = pt.lon,
                                )
                            }
                        }
                    }
                }
            }
            byId.values.toList()
        }

    suspend fun lookupNwsLocationContext(lat: Double, lon: Double): ScannerLocationContext? =
        withContext(Dispatchers.IO) {
            val url = String.format(Locale.US, "https://api.weather.gov/points/%.4f,%.4f", lat, lon)
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/geo+json")
                .get()
                .build()
            runCatching {
                HttpClientProvider.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val root = HttpClientProvider.json.parseToJsonElement(body).jsonObject
                    val props = root["properties"]?.jsonObject ?: return@use null
                    val relLoc = props["relativeLocation"]?.jsonObject
                        ?.get("properties")?.jsonObject
                    val city = relLoc?.get("city")?.jsonPrimitive?.content.orEmpty()
                    val state = relLoc?.get("state")?.jsonPrimitive?.content.orEmpty()
                    val countyUrl = props["county"]?.jsonPrimitive?.content.orEmpty()
                    val countyCode = countyUrl.substringAfterLast("/", "")
                    val query = URLEncoder.encode("$city $state $countyCode police fire scanner", "UTF-8")
                    ScannerLocationContext(
                        stateCode = state,
                        countyName = countyCode,
                        city = city,
                        broadcastifyUrl = "https://www.broadcastify.com/listen/search?q=$query",
                    )
                }
            }.getOrNull()
        }

    /**
     * Fetches Current Weather at the truck PLUS what's incoming toward the truck over the next 3 hours
     * and along the truck's forward heading / regional upwind storm approach (used in both Route & Free-Drive modes).
     */
    suspend fun fetchCurrentAndIncomingWeather(
        lat: Double,
        lon: Double,
        bearingDeg: Double,
        speedMph: Double,
    ): IncomingWeatherReport? = withContext(Dispatchers.IO) {
        data class ProbeSpec(val label: String, val dirLabel: String, val distMi: Int, val lat: Double, val lon: Double)

        val dirLabel = GeoUtils.cardinalHeading(bearingDeg)
        val probes = mutableListOf(
            ProbeSpec("At Truck", dirLabel, 0, lat, lon),
        )

        if (speedMph >= 5.0) {
            for (d in listOf(30, 75, 130)) {
                val p = GeoUtils.destinationPoint(lat, lon, bearingDeg, d.toDouble())
                probes.add(ProbeSpec("$d mi $dirLabel", dirLabel, d, p.lat, p.lon))
            }
        } else {
            for ((ang, lbl) in listOf(0.0 to "N", 90.0 to "E", 180.0 to "S", 270.0 to "W")) {
                val p = GeoUtils.destinationPoint(lat, lon, ang, 50.0)
                probes.add(ProbeSpec("50 mi $lbl", lbl, 50, p.lat, p.lon))
            }
        }
        // Upwind WNW approach probe (~50 mi west-northwest, typical US storm vector)
        val wnw = GeoUtils.destinationPoint(lat, lon, 295.0, 55.0)
        probes.add(ProbeSpec("55 mi WNW (Storm Approach)", "WNW", 55, wnw.lat, wnw.lon))

        val lats = probes.joinToString(",") { String.format(Locale.US, "%.4f", it.lat) }
        val lons = probes.joinToString(",") { String.format(Locale.US, "%.4f", it.lon) }

        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lats&longitude=$lons" +
            "&current=temperature_2m,precipitation,rain,snowfall,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m" +
            "&hourly=temperature_2m,precipitation,rain,snowfall,weather_code,wind_speed_10m,wind_gusts_10m,visibility,freezing_level_height" +
            "&temperature_unit=fahrenheit&wind_speed_unit=mph&precipitation_unit=inch" +
            "&timeformat=unixtime&timezone=auto&forecast_days=2"

        val req = Request.Builder().url(url).get().build()
        val parsedItems: List<JsonObject> = runCatching {
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                val el = HttpClientProvider.json.parseToJsonElement(body)
                when (el) {
                    is JsonArray -> el.map { it.jsonObject }
                    is JsonObject -> listOf(el)
                    else -> emptyList()
                }
            }
        }.getOrElse { emptyList() }

        if (parsedItems.isEmpty()) return@withContext null

        val nowSec = System.currentTimeMillis() / 1000L
        val truckObj = parsedItems[0]
        val truckCurrent = parseCurrentWeather(truckObj) ?: return@withContext null
        val truckSlots = parseHourlySlotsOnly(truckObj)

        // +1h, +2h, +3h at truck location
        val nextHours = listOf(1, 2, 3).mapNotNull { hr ->
            val targetSec = nowSec + hr * 3600L
            val slot = truckSlots.minByOrNull { abs(it.epochSeconds - targetSec) } ?: return@mapNotNull null
            val (sev, tags) = scoreSlotBasic(slot)
            IncomingWeatherPoint(
                label = "+${hr}h at truck",
                bearingLabel = "Local",
                distanceMiles = 0,
                lat = lat,
                lon = lon,
                etaMinutes = hr * 60,
                tempF = slot.tempF,
                conditionLabel = UsRoadKnowledge.wmoConditionLabel(slot.weatherCode),
                windGustMph = slot.windGustMph,
                precipInches = slot.precipInches,
                stormSeverityScore = sev,
                hazardTags = tags,
            )
        }

        // Directional ahead / upwind points
        val effectiveMph = speedMph.coerceAtLeast(60.0)
        val aheadPts = probes.drop(1).mapIndexedNotNull { idx, spec ->
            val obj = parsedItems.getOrNull(idx + 1) ?: return@mapIndexedNotNull null
            val slots = parseHourlySlotsOnly(obj)
            val etaMin = if (spec.dirLabel == "WNW") 60 else ((spec.distMi / effectiveMph) * 60.0).roundToInt()
            val targetSec = nowSec + etaMin * 60L
            val slot = slots.minByOrNull { abs(it.epochSeconds - targetSec) } ?: return@mapIndexedNotNull null
            val (sev, tags) = scoreSlotBasic(slot)
            IncomingWeatherPoint(
                label = spec.label,
                bearingLabel = spec.dirLabel,
                distanceMiles = spec.distMi,
                lat = spec.lat,
                lon = spec.lon,
                etaMinutes = etaMin,
                tempF = slot.tempF,
                conditionLabel = UsRoadKnowledge.wmoConditionLabel(slot.weatherCode),
                windGustMph = slot.windGustMph,
                precipInches = slot.precipInches,
                stormSeverityScore = sev,
                hazardTags = tags,
            )
        }

        // Fetch NWS alerts near current GPS & ahead
        val alertSamplePts = listOf(
            RoutePoint(0, lat, lon, 0.0, 0.0),
            RoutePoint(1, probes[1].lat, probes[1].lon, 50.0, 45.0),
        )
        val alerts = fetchNwsAlertsAlongRoute(alertSamplePts)

        val worst = (nextHours + aheadPts).maxByOrNull { it.stormSeverityScore }
        val headline = when {
            alerts.isNotEmpty() ->
                "${alerts.first().event} active nearby. Now ${truckCurrent.tempF.roundToInt()}°F ${truckCurrent.conditionLabel}."
            worst != null && worst.stormSeverityScore >= 30 ->
                "${worst.conditionLabel} (${worst.hazardTags.joinToString().ifBlank { "risk ${worst.stormSeverityScore}/100" }}) around ${worst.label} (~${worst.etaMinutes}m), gusts ${worst.windGustMph.roundToInt()} mph."
            else ->
                "Clear conditions at truck (${truckCurrent.tempF.roundToInt()}°F ${truckCurrent.conditionLabel}) and across incoming sectors for the next 3 hours."
        }

        IncomingWeatherReport(
            current = truckCurrent,
            nextHoursAtTruck = nextHours,
            aheadPoints = aheadPts,
            headline = headline,
            alerts = alerts,
        )
    }

    private fun parseCurrentWeather(obj: JsonObject): CurrentTruckWeather? {
        val cur = obj["current"]?.jsonObject ?: return null
        val temp = cur["temperature_2m"]?.jsonPrimitive?.doubleOrNull ?: 45.0
        val code = cur["weather_code"]?.jsonPrimitive?.intOrNull ?: 0
        val wind = cur["wind_speed_10m"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        val gust = cur["wind_gusts_10m"]?.jsonPrimitive?.doubleOrNull ?: wind
        val windDir = cur["wind_direction_10m"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        val precip = cur["precipitation"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        val snow = cur["snowfall"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        val visMeters = parseHourlySlotsOnly(obj).firstOrNull()?.visibilityMeters ?: 16000.0

        return CurrentTruckWeather(
            tempF = temp,
            conditionLabel = UsRoadKnowledge.wmoConditionLabel(code),
            weatherCode = code,
            windMph = wind,
            windGustMph = gust,
            windDirectionDeg = windDir,
            windDirectionCardinal = GeoUtils.cardinalHeading(windDir),
            precipInches = precip,
            snowInches = snow,
            visibilityMiles = (visMeters / 1609.344).coerceAtLeast(0.1),
            isFreezingRisk = temp <= 33.0 && (precip > 0.0 || snow > 0.0),
            fetchedAtEpochMs = System.currentTimeMillis(),
        )
    }

    private fun parseHourlySlotsOnly(obj: JsonObject): List<HourlyWeatherSlot> {
        val hourly = obj["hourly"]?.jsonObject ?: return emptyList()
        val times = hourly["time"]?.jsonArray ?: return emptyList()
        val temps = hourly["temperature_2m"]?.jsonArray
        val precips = hourly["precipitation"]?.jsonArray
        val rains = hourly["rain"]?.jsonArray
        val snows = hourly["snowfall"]?.jsonArray
        val codes = hourly["weather_code"]?.jsonArray
        val winds = hourly["wind_speed_10m"]?.jsonArray
        val gusts = hourly["wind_gusts_10m"]?.jsonArray
        val vis = hourly["visibility"]?.jsonArray
        val freeze = hourly["freezing_level_height"]?.jsonArray

        return times.indices.mapNotNull { i ->
            val epoch = times[i].jsonPrimitive.longOrNull ?: return@mapNotNull null
            val freezeMeters = freeze?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 3000.0
            HourlyWeatherSlot(
                epochSeconds = epoch,
                tempF = temps?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 45.0,
                precipInches = precips?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                rainInches = rains?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                snowInches = snows?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                weatherCode = codes?.getOrNull(i)?.jsonPrimitive?.intOrNull ?: 0,
                windMph = winds?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                windGustMph = gusts?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 0.0,
                visibilityMeters = vis?.getOrNull(i)?.jsonPrimitive?.doubleOrNull ?: 16000.0,
                freezingLevelFt = freezeMeters * 3.28084,
            )
        }
    }

    private fun scoreSlotBasic(slot: HourlyWeatherSlot): Pair<Int, List<String>> {
        var score = 0
        val tags = mutableListOf<String>()
        when (slot.weatherCode) {
            in 95..99 -> { score += 55; tags.add("Thunderstorm") }
            in 71..77, 85, 86 -> { score += 42; tags.add("Snow") }
            56, 57, 66, 67 -> { score += 52; tags.add("Ice/Freezing Rain") }
            63, 65, 81, 82 -> { score += 30; tags.add("Heavy Rain") }
            51, 53, 55, 61, 80 -> { score += 16; tags.add("Rain") }
            45, 48 -> { score += 24; tags.add("Fog") }
        }
        if (slot.windGustMph >= 50.0) { score += 32; tags.add("50+ mph Gusts") }
        else if (slot.windGustMph >= 35.0) { score += 16; tags.add("High Wind") }
        if (slot.visibilityMeters in 1.0..1600.0) { score += 22; tags.add("Low Vis") }
        if (slot.tempF <= 32.0 && (slot.precipInches > 0.01 || slot.snowInches > 0.0)) {
            score += 18; tags.add("Ice Risk")
        }
        return score.coerceIn(0, 100) to tags.distinct()
    }
}
