package com.roadpilot.us.ai

import com.roadpilot.us.data.network.HttpClientProvider
import com.roadpilot.us.domain.model.ScannerCall
import com.roadpilot.us.domain.model.ScannerSystem
import com.roadpilot.us.domain.model.TripIntelligence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.math.roundToInt

interface CopilotToolHandler {
    fun getLiveTripStatus(): String
    fun getWeatherAndStormForecast(): String
    fun optimizeStopAndSleepPlan(desiredSleepHours: Int?, maxMilesAhead: Int?): String
    fun setCityTimingRule(
        cityName: String,
        preferredStartHour: Int,
        preferredEndHour: Int,
        winterOnly: Boolean,
        note: String,
    ): String
    fun findRestAreas(maxMilesAhead: Int?, overnightOnly: Boolean?): String
    fun getNearbyScannerFeeds(): String
}

data class CopilotReply(
    val text: String,
    val interactionId: String?,
    val toolsUsed: List<String>,
    val usedOfflineFallback: Boolean = false,
)

/**
 * Gemini Interactions API v1 client (POST https://generativelanguage.googleapis.com/v1/interactions).
 * Uses gemini-4-hydrogen (default) or gemini-3.5-flash-lite with full multi-turn function calling.
 */
class GeminiCopilotClient(
    private val endpointUrl: String = DEFAULT_ENDPOINT,
) {
    companion object {
        const val DEFAULT_ENDPOINT = "https://generativelanguage.googleapis.com/v1/interactions"
        const val DEFAULT_MODEL = "gemini-4-hydrogen"

        val SYSTEM_INSTRUCTION = """
            You are RoadPilot US, a concise, safety-first cross-country road-trip co-pilot speaking to a driver in a car.
            Always use your live trip tools before answering questions about weather, storms, rest areas, sleep duration, city timing (like Chicago at 1 AM), fuel range, mountain passes, or nearby police/DOT scanners.
            Keep answers crisp, natural for text-to-speech (2–4 sentences unless asked for detail), and give exact mileages, local time zones, and clear recommendations.
            Never advise exceeding legal speed limits; pacing adjustments must stay within safe legal limits.
        """.trimIndent()
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun ask(
        apiKey: String,
        model: String,
        userMessage: String,
        previousInteractionId: String?,
        toolHandler: CopilotToolHandler,
        currentIntel: TripIntelligence?,
    ): CopilotReply = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext CopilotReply(
                text = OfflineCopilotFallback.answer(userMessage, currentIntel),
                interactionId = previousInteractionId,
                toolsUsed = listOf("offline_copilot"),
                usedOfflineFallback = true,
            )
        }

        val activeModel = if (model.isBlank()) DEFAULT_MODEL else model
        val toolsUsed = mutableListOf<String>()
        var currentPrevId = previousInteractionId
        var nextInput: JsonElement = JsonPrimitive(userMessage)
        var lastResponseText = ""

        runCatching {
            // Up to 5 tool-calling rounds per user turn
            for (round in 0 until 5) {
                val payload = buildInteractionRequest(
                    model = activeModel,
                    input = nextInput,
                    previousInteractionId = currentPrevId,
                )
                val responseObj = postInteraction(cleanKey, payload)
                currentPrevId = responseObj["id"]?.jsonPrimitive?.content ?: currentPrevId
                val status = responseObj["status"]?.jsonPrimitive?.content.orEmpty()
                val steps = responseObj["steps"]?.jsonArray ?: JsonArray(emptyList())

                val functionCalls = steps.filter {
                    it.jsonObject["type"]?.jsonPrimitive?.content == "function_call"
                }

                if (functionCalls.isNotEmpty() && (status == "requires_action" || status == "in_progress" || status == "completed")) {
                    val toolResults = buildJsonArray {
                        for (fc in functionCalls) {
                            val obj = fc.jsonObject
                            val callId = obj["id"]?.jsonPrimitive?.content ?: continue
                            val name = obj["name"]?.jsonPrimitive?.content ?: continue
                            val args = obj["arguments"]?.jsonObject ?: JsonObject(emptyMap())
                            toolsUsed.add(name)
                            val resultText = executeTool(name, args, toolHandler)
                            add(
                                buildJsonObject {
                                    put("type", "function_result")
                                    put("call_id", callId)
                                    put("name", name)
                                    put("result", resultText)
                                }
                            )
                        }
                    }
                    if (toolResults.isNotEmpty()) {
                        nextInput = toolResults
                        continue
                    }
                }

                lastResponseText = extractModelOutputText(steps)
                if (lastResponseText.isNotBlank()) break
            }

            if (lastResponseText.isBlank()) {
                lastResponseText = OfflineCopilotFallback.answer(userMessage, currentIntel)
            }

            CopilotReply(
                text = lastResponseText,
                interactionId = currentPrevId,
                toolsUsed = toolsUsed.distinct(),
                usedOfflineFallback = false,
            )
        }.getOrElse { err ->
            val fallback = OfflineCopilotFallback.answer(userMessage, currentIntel)
            CopilotReply(
                text = "$fallback\n(Gemini unavailable: ${err.message?.take(80) ?: "network error"} — answered from local trip cache)",
                interactionId = previousInteractionId,
                toolsUsed = (toolsUsed + "offline_fallback").distinct(),
                usedOfflineFallback = true,
            )
        }
    }

    fun buildInteractionRequest(
        model: String,
        input: JsonElement,
        previousInteractionId: String?,
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("system_instruction", SYSTEM_INSTRUCTION)
        put("tools", buildToolDeclarations())
        put("input", input)
        if (!previousInteractionId.isNullOrBlank()) {
            put("previous_interaction_id", previousInteractionId)
        }
    }

    fun extractModelOutputText(steps: JsonArray): String {
        val sb = StringBuilder()
        for (step in steps) {
            val obj = step.jsonObject
            if (obj["type"]?.jsonPrimitive?.content == "model_output") {
                val contentArr = obj["content"]?.jsonArray ?: continue
                for (part in contentArr) {
                    val pObj = part.jsonObject
                    if (pObj["type"]?.jsonPrimitive?.content == "text") {
                        val txt = pObj["text"]?.jsonPrimitive?.content.orEmpty()
                        if (txt.isNotBlank()) {
                            if (sb.isNotEmpty()) sb.append("\n")
                            sb.append(txt)
                        }
                    }
                }
            }
        }
        return sb.toString().trim()
    }

    private fun postInteraction(apiKey: String, payload: JsonObject): JsonObject {
        val req = Request.Builder()
            .url(endpointUrl)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        HttpClientProvider.client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code}: ${body.take(180)}")
            }
            return HttpClientProvider.json.parseToJsonElement(body).jsonObject
        }
    }

    private fun executeTool(name: String, args: JsonObject, handler: CopilotToolHandler): String {
        return when (name) {
            "get_live_trip_status" -> handler.getLiveTripStatus()
            "get_weather_and_storm_forecast" -> handler.getWeatherAndStormForecast()
            "optimize_stop_and_sleep_plan" -> handler.optimizeStopAndSleepPlan(
                desiredSleepHours = args["desired_sleep_hours"]?.jsonPrimitive?.intOrNull,
                maxMilesAhead = args["max_miles_ahead"]?.jsonPrimitive?.intOrNull,
            )
            "set_city_timing_rule" -> handler.setCityTimingRule(
                cityName = args["city_name"]?.jsonPrimitive?.content ?: "Chicago",
                preferredStartHour = args["preferred_start_hour"]?.jsonPrimitive?.intOrNull ?: 0,
                preferredEndHour = args["preferred_end_hour"]?.jsonPrimitive?.intOrNull ?: 4,
                winterOnly = args["winter_only"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false,
                note = args["note"]?.jsonPrimitive?.content ?: "Driver requested window",
            )
            "find_rest_areas" -> handler.findRestAreas(
                maxMilesAhead = args["max_miles_ahead"]?.jsonPrimitive?.intOrNull,
                overnightOnly = args["overnight_only"]?.jsonPrimitive?.content?.toBooleanStrictOrNull(),
            )
            "get_nearby_scanner_feeds" -> handler.getNearbyScannerFeeds()
            else -> "Unknown tool: $name"
        }
    }

    fun buildToolDeclarations(): JsonArray = buildJsonArray {
        add(
            toolDef(
                name = "get_live_trip_status",
                description = "Gets current GPS speed, cardinal heading, state, deadline slack, active NWS alerts, fuel warnings, mountain pass advisories, and the top optimization recommendation.",
                properties = buildJsonObject {},
                required = emptyList(),
            )
        )
        add(
            toolDef(
                name = "get_weather_and_storm_forecast",
                description = "Gets the time-shifted future weather forecast along the upcoming route checkpoints (arrival local time, storm severity 0-100, wind gusts, snow/rain, visibility, and metro timing).",
                properties = buildJsonObject {},
                required = emptyList(),
            )
        )
        add(
            toolDef(
                name = "optimize_stop_and_sleep_plan",
                description = "Finds the best pull-over, sleep, or legal pace scenario to avoid storms and align metro arrival windows while meeting the destination deadline.",
                properties = buildJsonObject {
                    put("desired_sleep_hours", buildJsonObject {
                        put("type", "integer")
                        put("description", "Optional desired sleep/wait hours (e.g., 2, 4, 6, 8).")
                    })
                    put("max_miles_ahead", buildJsonObject {
                        put("type", "integer")
                        put("description", "Maximum miles ahead to consider stops (default 250).")
                    })
                },
                required = emptyList(),
            )
        )
        add(
            toolDef(
                name = "set_city_timing_rule",
                description = "Adds or updates a preferred driving time window for a US metro city (e.g. drive through Chicago between 0 and 4 AM in winter).",
                properties = buildJsonObject {
                    put("city_name", buildJsonObject {
                        put("type", "string")
                        put("description", "City name, e.g. Chicago, Denver, Atlanta.")
                    })
                    put("preferred_start_hour", buildJsonObject {
                        put("type", "integer")
                        put("description", "Start hour 0-23 (e.g. 0 for midnight, 23 for 11 PM).")
                    })
                    put("preferred_end_hour", buildJsonObject {
                        put("type", "integer")
                        put("description", "End hour 0-23 (e.g. 4 for 4 AM).")
                    })
                    put("winter_only", buildJsonObject {
                        put("type", "boolean")
                        put("description", "Whether the rule only applies in winter months (Nov-Mar).")
                    })
                    put("note", buildJsonObject {
                        put("type", "string")
                        put("description", "Short reason for the rule.")
                    })
                },
                required = listOf("city_name", "preferred_start_hour", "preferred_end_hour"),
            )
        )
        add(
            toolDef(
                name = "find_rest_areas",
                description = "Lists upcoming state rest areas and 24-hour truck stops along the route with distance ahead and state overnight parking rules.",
                properties = buildJsonObject {
                    put("max_miles_ahead", buildJsonObject {
                        put("type", "integer")
                        put("description", "Search radius ahead in miles (default 180).")
                    })
                    put("overnight_only", buildJsonObject {
                        put("type", "boolean")
                        put("description", "If true, filter to stops suitable for multi-hour overnight sleeping.")
                    })
                },
                required = emptyList(),
            )
        )
        add(
            toolDef(
                name = "get_nearby_scanner_feeds",
                description = "Returns nearby public-safety/DOT OpenMHz scanner systems, recent radio call summaries, and any state mobile-scanner legal warnings.",
                properties = buildJsonObject {},
                required = emptyList(),
            )
        )
    }

    private fun toolDef(
        name: String,
        description: String,
        properties: JsonObject,
        required: List<String>,
    ): JsonObject = buildJsonObject {
        put("type", "function")
        put("name", name)
        put("description", description)
        put("parameters", buildJsonObject {
            put("type", "object")
            put("properties", properties)
            if (required.isNotEmpty()) {
                put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
            }
        })
    }
}

fun formatScannerSummaryForAi(
    systems: List<ScannerSystem>,
    calls: List<ScannerCall>,
    lawWarning: String?,
): String {
    val sysText = if (systems.isEmpty()) "No active OpenMHz systems within 85 miles." else {
        systems.take(4).joinToString("; ") { "${it.name} (${it.shortName}, ${it.distanceMiles.roundToInt()} mi)" }
    }
    val callText = if (calls.isEmpty()) "No recent calls loaded." else {
        calls.take(5).joinToString("; ") { "${it.talkgroupTag}: ${it.description} (${it.durationSec}s)" }
    }
    val law = lawWarning?.let { " Legal notice: $it" } ?: ""
    return "Nearby systems: $sysText. Recent calls: $callText.$law"
}
