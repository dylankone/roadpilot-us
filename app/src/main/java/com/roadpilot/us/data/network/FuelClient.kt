package com.roadpilot.us.data.network

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.FuelStation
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

class FuelClient {

    suspend fun fetchNearbyStations(
        lat: Double,
        lon: Double,
        stateHint: String = "",
    ): List<FuelStation> = withContext(Dispatchers.IO) {
        val arcGis = fetchFromArcGis(lat, lon, stateHint)
        if (arcGis.isNotEmpty()) {
            return@withContext arcGis.sortedBy { it.distanceMiles }.take(25)
        }

        val nominatim = fetchFromNominatim(lat, lon, stateHint)
        if (nominatim.isNotEmpty()) {
            return@withContext nominatim.sortedBy { it.distanceMiles }.take(25)
        }

        val overpassBackup = fetchFromOverpassMirrors(lat, lon, stateHint)
        overpassBackup.sortedBy { it.distanceMiles }.take(25)
    }

    private fun fetchFromArcGis(
        lat: Double,
        lon: Double,
        stateHint: String,
    ): List<FuelStation> {
        val url = String.format(
            Locale.US,
            "https://geocode.arcgis.com/arcgis/rest/services/World/GeocodeServer/findAddressCandidates?f=json&category=Gas%%20Station&location=%.6f,%.6f&maxLocations=30&outFields=PlaceName,Place_addr,RegionAbbr,Distance",
            lon,
            lat,
        )
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                parseArcGisFuelJson(body, lat, lon, stateHint)
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchFromNominatim(
        lat: Double,
        lon: Double,
        stateHint: String,
    ): List<FuelStation> {
        val boxes = listOf(0.35 to 0.45, 0.75 to 0.95)
        for ((dLat, dLon) in boxes) {
            val url = String.format(
                Locale.US,
                "https://nominatim.openstreetmap.org/search?format=jsonv2&q=gas+station&viewbox=%.4f,%.4f,%.4f,%.4f&bounded=1&limit=25&extratags=1&addressdetails=1",
                lon - dLon,
                lat + dLat,
                lon + dLon,
                lat - dLat,
            )
            val req = Request.Builder().url(url).get().build()
            val parsed = runCatching {
                HttpClientProvider.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    parseNominatimFuelJson(body, lat, lon, stateHint)
                }
            }.getOrDefault(emptyList())
            if (parsed.size >= 4) return parsed
            if (parsed.isNotEmpty() && dLat > 0.5) return parsed
        }
        return emptyList()
    }

    private fun fetchFromOverpassMirrors(
        lat: Double,
        lon: Double,
        stateHint: String,
    ): List<FuelStation> {
        val mirrors = listOf(
            "https://overpass.private.coffee/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
        )
        val query = String.format(
            Locale.US,
            """
            [out:json][timeout:10];
            (
              node["amenity"="fuel"](around:25000,%.4f,%.4f);
              way["amenity"="fuel"](around:25000,%.4f,%.4f);
            );
            out center 40;
            """.trimIndent(),
            lat, lon, lat, lon,
        )

        for (endpoint in mirrors) {
            val req = Request.Builder()
                .url(endpoint)
                .post(FormBody.Builder().add("data", query).build())
                .build()
            val stations = runCatching {
                HttpClientProvider.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    if (!body.trimStart().startsWith("{")) return@use emptyList()
                    val root = HttpClientProvider.json.parseToJsonElement(body).jsonObject
                    val elements = root["elements"]?.jsonArray ?: return@use emptyList()
                    val found = linkedMapOf<String, FuelStation>()
                    for (el in elements) {
                        val obj = el.jsonObject
                        val id = obj["id"]?.jsonPrimitive?.content ?: continue
                        val sLat = obj["lat"]?.jsonPrimitive?.doubleOrNull
                            ?: obj["center"]?.jsonObject?.get("lat")?.jsonPrimitive?.doubleOrNull
                            ?: continue
                        val sLon = obj["lon"]?.jsonPrimitive?.doubleOrNull
                            ?: obj["center"]?.jsonObject?.get("lon")?.jsonPrimitive?.doubleOrNull
                            ?: continue
                        val tags = obj["tags"]?.jsonObject ?: continue

                        val brand = tags["brand"]?.jsonPrimitive?.content.orEmpty()
                        val name = tags["name"]?.jsonPrimitive?.content.orEmpty()
                            .ifBlank { if (brand.isNotBlank()) brand else "Fuel Station" }
                        val stateCode = tags["addr:state"]?.jsonPrimitive?.content?.uppercase()
                            ?.takeIf { it.length == 2 }
                            ?: stateHint.takeIf { it.length == 2 }
                            ?: UsRoadKnowledge.stateBoundsEstimate(sLat, sLon)

                        val street = listOfNotNull(
                            tags["addr:housenumber"]?.jsonPrimitive?.content,
                            tags["addr:street"]?.jsonPrimitive?.content,
                        ).joinToString(" ")
                        val city = tags["addr:city"]?.jsonPrimitive?.content.orEmpty()
                        val address = listOf(street, city).filter { it.isNotBlank() }.joinToString(", ")

                        val dieselTag = tags["fuel:diesel"]?.jsonPrimitive?.content.orEmpty()
                        val hgvTag = tags["hgv"]?.jsonPrimitive?.content.orEmpty()
                        val truckBrand = isTruckOrMajor24hBrand(brand.ifBlank { name })
                        val hasDiesel = dieselTag.equals("yes", true) || hgvTag.equals("yes", true) || truckBrand || dieselTag.isBlank()
                        val hours = tags["opening_hours"]?.jsonPrimitive?.content.orEmpty()
                        val is24h = hours.contains("24/7") || truckBrand
                        val dist = GeoUtils.milesBetween(lat, lon, sLat, sLon)
                        val (reg, diesel, note) = UsRoadKnowledge.estimateStationPrices(stateCode, brand.ifBlank { name })

                        found[id] = FuelStation(
                            id = "fuel_$id",
                            name = name,
                            brand = brand,
                            lat = sLat,
                            lon = sLon,
                            stateCode = stateCode,
                            distanceMiles = dist,
                            hasDiesel = hasDiesel,
                            is24Hours = is24h,
                            estRegularPrice = reg,
                            estDieselPrice = diesel,
                            priceNote = note,
                            address = address,
                        )
                    }
                    found.values.toList()
                }
            }.getOrDefault(emptyList())
            if (stations.isNotEmpty()) return stations
        }
        return emptyList()
    }

    fun gasBuddySearchUrl(lat: Double, lon: Double): String =
        String.format(Locale.US, "https://www.gasbuddy.com/home?lat=%.4f&lng=%.4f", lat, lon)

    companion object {
        private val EXCLUDED_FACILITY_KEYWORDS = listOf(
            "power plant",
            "refinery",
            "pipeline",
            "substation",
        )

        private val TRUCK_24H_KEYWORDS = listOf(
            "love", "pilot", "flying j", "ta ", "travelcenters", "petro",
            "buc-ee", "quiktrip", "kwik trip", "kwik star", "sheetz",
            "wawa", "maverik", "sapp bros", "7-eleven", "circle k",
        )

        private val KNOWN_BRANDS = listOf(
            "Love's", "Pilot", "Flying J", "TA", "Petro", "Buc-ee's", "QuikTrip",
            "Kwik Trip", "Kwik Star", "Casey's", "Maverik", "Sapp Bros", "Sheetz",
            "Wawa", "RaceTrac", "Shell", "Chevron", "BP", "Exxon", "Mobil",
            "Sinclair", "Conoco", "Phillips 66", "Valero", "Marathon", "Circle K",
            "Speedway", "Kum & Go", "7-Eleven", "Costco", "Sam's Club", "Walmart",
            "Hy-Vee", "Amoco", "Sunoco", "Texaco", "Citgo", "Arco",
        )

        private fun inferBrand(name: String): String {
            for (b in KNOWN_BRANDS) {
                val base = b.removeSuffix("'s")
                if (name.contains(base, ignoreCase = true)) return b
            }
            return ""
        }

        private fun isTruckOrMajor24hBrand(nameOrBrand: String): Boolean {
            val lower = nameOrBrand.lowercase(Locale.US)
            return TRUCK_24H_KEYWORDS.any { lower.contains(it) } ||
                lower == "ta" || lower.startsWith("ta ") || lower.endsWith(" ta")
        }

        private fun deduplicateAndSort(stations: List<FuelStation>): List<FuelStation> {
            val deduped = mutableListOf<FuelStation>()
            for (st in stations.sortedBy { it.distanceMiles }) {
                val nearDup = deduped.any {
                    GeoUtils.milesBetween(it.lat, it.lon, st.lat, st.lon) < 0.06
                }
                if (!nearDup) deduped.add(st)
            }
            return deduped
        }

        fun parseArcGisFuelJson(
            body: String,
            refLat: Double,
            refLon: Double,
            stateHint: String = "",
        ): List<FuelStation> {
            if (body.isBlank()) return emptyList()
            val root = runCatching { HttpClientProvider.json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return emptyList()
            val candidates = root["candidates"]?.jsonArray ?: return emptyList()

            val parsed = mutableListOf<FuelStation>()
            for ((idx, el) in candidates.withIndex()) {
                val obj = el.jsonObject
                val loc = obj["location"]?.jsonObject ?: continue
                val sLat = loc["y"]?.jsonPrimitive?.doubleOrNull ?: continue
                val sLon = loc["x"]?.jsonPrimitive?.doubleOrNull ?: continue
                if (sLat !in -90.0..90.0 || sLon !in -180.0..180.0 || (sLat == 0.0 && sLon == 0.0)) continue

                val attrs = obj["attributes"]?.jsonObject
                val rawName = attrs?.get("PlaceName")?.jsonPrimitive?.content.orEmpty()
                    .ifBlank { obj["address"]?.jsonPrimitive?.content.orEmpty() }
                    .ifBlank { "Gas Station" }

                val lowerName = rawName.lowercase(Locale.US)
                if (EXCLUDED_FACILITY_KEYWORDS.any { lowerName.contains(it) }) continue

                val dist = GeoUtils.milesBetween(refLat, refLon, sLat, sLon)
                if (dist > 80.0) continue

                val addr = attrs?.get("Place_addr")?.jsonPrimitive?.content.orEmpty()
                val region = attrs?.get("RegionAbbr")?.jsonPrimitive?.content.orEmpty()
                    .uppercase(Locale.US)
                    .takeIf { it.length == 2 }
                    ?: stateHint.uppercase(Locale.US).takeIf { it.length == 2 }
                    ?: UsRoadKnowledge.stateBoundsEstimate(sLat, sLon)

                val brand = inferBrand(rawName)
                val is24h = isTruckOrMajor24hBrand(brand.ifBlank { rawName })
                val (reg, diesel, note) = UsRoadKnowledge.estimateStationPrices(region, brand.ifBlank { rawName })

                parsed.add(
                    FuelStation(
                        id = String.format(Locale.US, "arcgis_%d_%.4f_%.4f", idx, sLat, sLon),
                        name = rawName,
                        brand = brand,
                        lat = sLat,
                        lon = sLon,
                        stateCode = region,
                        distanceMiles = dist,
                        hasDiesel = true,
                        is24Hours = is24h,
                        estRegularPrice = reg,
                        estDieselPrice = diesel,
                        priceNote = note,
                        address = addr,
                    )
                )
            }
            return deduplicateAndSort(parsed)
        }

        fun parseNominatimFuelJson(
            body: String,
            refLat: Double,
            refLon: Double,
            stateHint: String = "",
        ): List<FuelStation> {
            if (body.isBlank()) return emptyList()
            val arr = runCatching { HttpClientProvider.json.parseToJsonElement(body).jsonArray }.getOrNull()
                ?: return emptyList()

            val parsed = mutableListOf<FuelStation>()
            for ((idx, el) in arr.withIndex()) {
                val obj = el.jsonObject
                val sLat = obj["lat"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: continue
                val sLon = obj["lon"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: continue
                if (sLat !in -90.0..90.0 || sLon !in -180.0..180.0 || (sLat == 0.0 && sLon == 0.0)) continue

                val dist = GeoUtils.milesBetween(refLat, refLon, sLat, sLon)
                if (dist > 80.0) continue

                val addrObj = obj["address"]?.jsonObject
                val rawName = obj["name"]?.jsonPrimitive?.content.orEmpty()
                    .ifBlank { addrObj?.get("amenity")?.jsonPrimitive?.content.orEmpty() }
                    .ifBlank { addrObj?.get("road")?.jsonPrimitive?.content?.let { "Fuel on $it" }.orEmpty() }
                    .ifBlank { "Fuel Station" }

                val isoState = addrObj?.get("ISO3166-2-lvl4")?.jsonPrimitive?.content.orEmpty()
                    .removePrefix("US-")
                    .uppercase(Locale.US)
                    .takeIf { it.length == 2 }
                    ?: stateHint.uppercase(Locale.US).takeIf { it.length == 2 }
                    ?: UsRoadKnowledge.stateBoundsEstimate(sLat, sLon)

                val road = addrObj?.get("road")?.jsonPrimitive?.content.orEmpty()
                val locality = addrObj?.get("city")?.jsonPrimitive?.content
                    ?: addrObj?.get("town")?.jsonPrimitive?.content
                    ?: addrObj?.get("village")?.jsonPrimitive?.content
                    ?: ""
                val addrLine = listOf(road, locality).filter { it.isNotBlank() }.joinToString(", ")

                val osmId = obj["osm_id"]?.jsonPrimitive?.content ?: idx.toString()
                val brand = inferBrand(rawName)
                val is24h = isTruckOrMajor24hBrand(brand.ifBlank { rawName })
                val (reg, diesel, note) = UsRoadKnowledge.estimateStationPrices(isoState, brand.ifBlank { rawName })

                parsed.add(
                    FuelStation(
                        id = "nom_$osmId",
                        name = rawName,
                        brand = brand,
                        lat = sLat,
                        lon = sLon,
                        stateCode = isoState,
                        distanceMiles = dist,
                        hasDiesel = true,
                        is24Hours = is24h,
                        estRegularPrice = reg,
                        estDieselPrice = diesel,
                        priceNote = note,
                        address = addrLine,
                    )
                )
            }
            return deduplicateAndSort(parsed)
        }
    }
}
