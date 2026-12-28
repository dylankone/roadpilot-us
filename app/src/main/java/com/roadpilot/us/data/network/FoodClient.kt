package com.roadpilot.us.data.network

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.FoodCategory
import com.roadpilot.us.domain.model.FoodPlace
import com.roadpilot.us.domain.util.GeoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.util.Locale
import kotlin.random.Random

class FoodClient {

    suspend fun fetchNearbyFood(
        lat: Double,
        lon: Double,
        stateHint: String = "",
    ): List<FoodPlace> = withContext(Dispatchers.IO) {
        val arcMerged = coroutineScope {
            val fastDeferred = async { fetchArcGisCategory("Fast%20Food", lat, lon, stateHint, 30, FoodCategory.FAST_FOOD) }
            val foodDeferred = async { fetchArcGisCategory("Food", lat, lon, stateHint, 40, FoodCategory.RESTAURANT) }
            fastDeferred.await() + foodDeferred.await()
        }

        if (arcMerged.isNotEmpty()) {
            return@withContext deduplicateAndSort(arcMerged).take(50)
        }

        val nomMerged = coroutineScope {
            val restDef = async { fetchNominatimFood("restaurant", lat, lon, stateHint, FoodCategory.RESTAURANT) }
            val fastDef = async { fetchNominatimFood("fast+food", lat, lon, stateHint, FoodCategory.FAST_FOOD) }
            restDef.await() + fastDef.await()
        }
        deduplicateAndSort(nomMerged).take(50)
    }

    private fun fetchArcGisCategory(
        encodedCategory: String,
        lat: Double,
        lon: Double,
        stateHint: String,
        maxLocations: Int,
        defaultCategory: FoodCategory,
    ): List<FoodPlace> {
        val url = String.format(
            Locale.US,
            "https://geocode.arcgis.com/arcgis/rest/services/World/GeocodeServer/findAddressCandidates?f=json&category=%s&location=%.6f,%.6f&maxLocations=%d&outFields=PlaceName,Place_addr,RegionAbbr,Type,Distance",
            encodedCategory,
            lon,
            lat,
            maxLocations,
        )
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                parseArcGisFoodJson(body, lat, lon, stateHint, defaultCategory)
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchNominatimFood(
        encodedQuery: String,
        lat: Double,
        lon: Double,
        stateHint: String,
        category: FoodCategory,
    ): List<FoodPlace> {
        val dLat = 0.25
        val dLon = 0.30
        val url = String.format(
            Locale.US,
            "https://nominatim.openstreetmap.org/search?format=jsonv2&q=%s&viewbox=%.4f,%.4f,%.4f,%.4f&bounded=1&limit=20&addressdetails=1",
            encodedQuery,
            lon - dLon,
            lat + dLat,
            lon + dLon,
            lat - dLat,
        )
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            HttpClientProvider.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                parseNominatimFoodJson(body, lat, lon, stateHint, category)
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private val FAST_FOOD_CHAINS = listOf(
            "mcdonald", "wendy", "burger king", "taco bell", "chick-fil-a", "culver",
            "subway", "jimmy john", "arby", "sonic", "kfc", "popeyes", "dairy queen",
            "hardee", "carl's jr", "jack in the box", "whataburger", "in-n-out",
            "five guys", "chipotle", "panda express", "panera", "potbelly",
            "jersey mike", "firehouse subs", "raising cane", "zaxby", "freddy",
            "steak 'n shake", "checkers", "rally", "del taco", "el pollo loco",
            "qdoba", "domino", "pizza hut", "little caesars", "papa john",
            "dunkin", "starbucks", "caribou", "tim hortons", "dutch bros",
            "bojangles", "church's", "wingstop", "white castle", "krystal",
            "a&w", "long john silver", "captain d", "shake shack", "portillo",
            "runza", "taco john", "fuzzy", "pancheros", "noodles", "moe's",
            "blaze pizza", "mod pizza", "b-bop",
        )

        private val SITDOWN_RESTAURANT_KEYWORDS = listOf(
            "chophouse", "steakhouse", "steak house", "kitchen & bar", "bar & grill",
            "grill & bar", "bistro", "brewpub", "brewery", "tavern", "trattoria",
            "osteria", "supper club", "diner", "pub", "grill",
        )

        private fun classifyFoodPlace(
            name: String,
            rawArcGisType: String,
            defaultCategory: FoodCategory,
        ): FoodCategory {
            val lowerName = name.lowercase(Locale.US)
            if (FAST_FOOD_CHAINS.any { lowerName.contains(it) }) {
                return FoodCategory.FAST_FOOD
            }
            if (SITDOWN_RESTAURANT_KEYWORDS.any { lowerName.contains(it) }) {
                return FoodCategory.RESTAURANT
            }
            if (rawArcGisType.equals("Fast Food", ignoreCase = true)) {
                return FoodCategory.FAST_FOOD
            }
            if (rawArcGisType.isNotBlank() && !rawArcGisType.equals("Food", ignoreCase = true)) {
                return FoodCategory.RESTAURANT
            }
            return defaultCategory
        }

        private fun deduplicateAndSort(places: List<FoodPlace>): List<FoodPlace> {
            val out = mutableListOf<FoodPlace>()
            for (p in places.sortedBy { it.distanceMiles }) {
                val normName = p.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                val dupIdx = out.indexOfFirst { existing ->
                    val exNorm = existing.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                    val dist = GeoUtils.milesBetween(existing.lat, existing.lon, p.lat, p.lon)
                    (dist < 0.04 && exNorm == normName) || (dist < 0.015 && exNorm.contains(normName))
                }
                if (dupIdx < 0) {
                    out.add(p)
                } else {
                    val existing = out[dupIdx]
                    // Prefer specific cuisineType / Restaurant metadata if duplicate came from generic Fast Food query
                    if (existing.cuisineType == "Fast Food" && p.cuisineType != "Fast Food" && p.category == FoodCategory.RESTAURANT) {
                        out[dupIdx] = p
                    }
                }
            }
            return out.sortedBy { it.distanceMiles }
        }

        fun parseArcGisFoodJson(
            body: String,
            refLat: Double,
            refLon: Double,
            stateHint: String = "",
            defaultCategory: FoodCategory = FoodCategory.RESTAURANT,
        ): List<FoodPlace> {
            if (body.isBlank()) return emptyList()
            val root = runCatching { HttpClientProvider.json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return emptyList()
            val candidates = root["candidates"]?.jsonArray ?: return emptyList()

            val out = mutableListOf<FoodPlace>()
            for ((idx, el) in candidates.withIndex()) {
                val obj = el.jsonObject
                val loc = obj["location"]?.jsonObject ?: continue
                val sLat = loc["y"]?.jsonPrimitive?.doubleOrNull ?: continue
                val sLon = loc["x"]?.jsonPrimitive?.doubleOrNull ?: continue
                if (sLat !in -90.0..90.0 || sLon !in -180.0..180.0 || (sLat == 0.0 && sLon == 0.0)) continue

                val dist = GeoUtils.milesBetween(refLat, refLon, sLat, sLon)
                if (dist > 45.0) continue

                val attrs = obj["attributes"]?.jsonObject
                val name = attrs?.get("PlaceName")?.jsonPrimitive?.content.orEmpty()
                    .ifBlank { obj["address"]?.jsonPrimitive?.content.orEmpty() }
                    .ifBlank { if (defaultCategory == FoodCategory.FAST_FOOD) "Fast Food Spot" else "Restaurant" }

                val rawType = attrs?.get("Type")?.jsonPrimitive?.content.orEmpty()
                val category = classifyFoodPlace(name, rawType, defaultCategory)
                val cuisine = if (rawType.equals("Fast Food", ignoreCase = true) && category == FoodCategory.RESTAURANT) {
                    "Restaurant"
                } else {
                    rawType.ifBlank { if (category == FoodCategory.FAST_FOOD) "Fast Food" else "Restaurant" }
                }

                val addr = attrs?.get("Place_addr")?.jsonPrimitive?.content.orEmpty()
                val region = attrs?.get("RegionAbbr")?.jsonPrimitive?.content.orEmpty()
                    .uppercase(Locale.US)
                    .takeIf { it.length == 2 }
                    ?: stateHint.uppercase(Locale.US).takeIf { it.length == 2 }
                    ?: UsRoadKnowledge.stateBoundsEstimate(sLat, sLon)

                out.add(
                    FoodPlace(
                        id = String.format(Locale.US, "arcfood_%s_%d_%.4f_%.4f", category.name.lowercase(Locale.US), idx, sLat, sLon),
                        name = name,
                        category = category,
                        cuisineType = cuisine,
                        address = addr,
                        stateCode = region,
                        lat = sLat,
                        lon = sLon,
                        distanceMiles = dist,
                    )
                )
            }
            return deduplicateAndSort(out)
        }

        fun parseNominatimFoodJson(
            body: String,
            refLat: Double,
            refLon: Double,
            stateHint: String = "",
            category: FoodCategory = FoodCategory.RESTAURANT,
        ): List<FoodPlace> {
            if (body.isBlank()) return emptyList()
            val arr = runCatching { HttpClientProvider.json.parseToJsonElement(body).jsonArray }.getOrNull()
                ?: return emptyList()

            val out = mutableListOf<FoodPlace>()
            for ((idx, el) in arr.withIndex()) {
                val obj = el.jsonObject
                val sLat = obj["lat"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: continue
                val sLon = obj["lon"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: continue
                if (sLat !in -90.0..90.0 || sLon !in -180.0..180.0 || (sLat == 0.0 && sLon == 0.0)) continue

                val dist = GeoUtils.milesBetween(refLat, refLon, sLat, sLon)
                if (dist > 45.0) continue

                val addrObj = obj["address"]?.jsonObject
                val name = obj["name"]?.jsonPrimitive?.content.orEmpty()
                    .ifBlank { addrObj?.get("amenity")?.jsonPrimitive?.content.orEmpty() }
                    .ifBlank { if (category == FoodCategory.FAST_FOOD) "Fast Food" else "Restaurant" }

                val isoState = addrObj?.get("ISO3166-2-lvl4")?.jsonPrimitive?.content.orEmpty()
                    .removePrefix("US-")
                    .uppercase(Locale.US)
                    .takeIf { it.length == 2 }
                    ?: stateHint.uppercase(Locale.US).takeIf { it.length == 2 }
                    ?: UsRoadKnowledge.stateBoundsEstimate(sLat, sLon)

                val road = addrObj?.get("road")?.jsonPrimitive?.content.orEmpty()
                val town = addrObj?.get("city")?.jsonPrimitive?.content
                    ?: addrObj?.get("town")?.jsonPrimitive?.content
                    ?: addrObj?.get("village")?.jsonPrimitive?.content
                    ?: ""
                val addrLine = listOf(road, town).filter { it.isNotBlank() }.joinToString(", ")
                val osmId = obj["osm_id"]?.jsonPrimitive?.content ?: idx.toString()

                out.add(
                    FoodPlace(
                        id = "nomfood_$osmId",
                        name = name,
                        category = category,
                        cuisineType = if (category == FoodCategory.FAST_FOOD) "Fast Food" else "Restaurant",
                        address = addrLine,
                        stateCode = isoState,
                        lat = sLat,
                        lon = sLon,
                        distanceMiles = dist,
                    )
                )
            }
            return deduplicateAndSort(out)
        }

        fun pickRandomFood(
            places: List<FoodPlace>,
            category: FoodCategory,
            excludeId: String? = null,
            random: Random = Random.Default,
        ): FoodPlace? {
            val matching = places.filter { it.category == category }
            if (matching.isEmpty()) return null
            val pool = if (matching.size > 1 && excludeId != null) {
                matching.filter { it.id != excludeId }.ifEmpty { matching }
            } else {
                matching
            }
            return pool[random.nextInt(pool.size)]
        }
    }
}
