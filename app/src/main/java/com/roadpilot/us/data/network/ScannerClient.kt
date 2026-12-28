package com.roadpilot.us.data.network

import com.roadpilot.us.domain.model.ScannerCall
import com.roadpilot.us.domain.model.ScannerSystem
import com.roadpilot.us.domain.util.GeoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.time.Instant

class ScannerClient {

    suspend fun findNearbySystems(lat: Double, lon: Double, maxRadiusMiles: Double = 85.0): List<ScannerSystem> =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url("https://api.openmhz.com/systems").get().build()
            runCatching {
                HttpClientProvider.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    val el = HttpClientProvider.json.parseToJsonElement(body)
                    val arr: JsonArray = when (el) {
                        is JsonArray -> el
                        is JsonObject -> el["systems"]?.jsonArray ?: JsonArray(emptyList())
                        else -> JsonArray(emptyList())
                    }
                    arr.mapNotNull { item ->
                        val obj = item.jsonObject
                        val shortName = obj["shortName"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val active = obj["active"]?.jsonPrimitive?.booleanOrNull ?: true
                        if (!active) return@mapNotNull null

                        val sLat = obj["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                        val sLon = obj["lng"]?.jsonPrimitive?.doubleOrNull
                            ?: obj["lon"]?.jsonPrimitive?.doubleOrNull
                            ?: return@mapNotNull null

                        val dist = GeoUtils.milesBetween(lat, lon, sLat, sLon)
                        if (dist > maxRadiusMiles) return@mapNotNull null

                        ScannerSystem(
                            shortName = shortName,
                            name = obj["name"]?.jsonPrimitive?.content ?: shortName,
                            city = obj["city"]?.jsonPrimitive?.content.orEmpty(),
                            state = obj["state"]?.jsonPrimitive?.content.orEmpty(),
                            county = obj["county"]?.jsonPrimitive?.content.orEmpty(),
                            lat = sLat,
                            lon = sLon,
                            distanceMiles = dist,
                            active = active,
                        )
                    }.sortedBy { it.distanceMiles }.take(8)
                }
            }.getOrElse { emptyList() }
        }

    suspend fun fetchRecentCalls(shortName: String): List<ScannerCall> =
        withContext(Dispatchers.IO) {
            val url = "https://api.openmhz.com/$shortName/calls"
            val req = Request.Builder().url(url).get().build()
            runCatching {
                HttpClientProvider.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    val el = HttpClientProvider.json.parseToJsonElement(body)
                    val arr: JsonArray = when (el) {
                        is JsonObject -> el["calls"]?.jsonArray ?: JsonArray(emptyList())
                        is JsonArray -> el
                        else -> JsonArray(emptyList())
                    }
                    arr.mapNotNull { item ->
                        val obj = item.jsonObject
                        val id = obj["_id"]?.jsonPrimitive?.content
                            ?: obj["id"]?.jsonPrimitive?.content
                            ?: return@mapNotNull null
                        val audioUrl = obj["url"]?.jsonPrimitive?.content ?: return@mapNotNull null
                        val talkgroup = obj["talkgroupNum"]?.jsonPrimitive?.content ?: "TG"
                        val timeIso = obj["time"]?.jsonPrimitive?.content.orEmpty()
                        val tsSec = runCatching { Instant.parse(timeIso).epochSecond }.getOrElse { System.currentTimeMillis() / 1000L }
                        val len = obj["len"]?.jsonPrimitive?.intOrNull ?: 0

                        ScannerCall(
                            id = id,
                            systemShortName = shortName,
                            talkgroupTag = "TG $talkgroup",
                            description = obj["description"]?.jsonPrimitive?.content
                                ?: obj["alphaTag"]?.jsonPrimitive?.content
                                ?: "$shortName Dispatch",
                            audioUrl = audioUrl,
                            timestampEpochSec = tsSec,
                            durationSec = len,
                        )
                    }.take(20)
                }
            }.getOrElse { emptyList() }
        }
}
