package com.roadpilot.us.ai

import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.TripIntelligence
import kotlin.math.roundToInt

object OfflineCopilotFallback {

    fun answer(query: String, intel: TripIntelligence?): String {
        if (intel == null) {
            return "No active route loaded yet. Set your destination or load a cross-country route in Setup."
        }
        val q = query.lowercase()
        val top = intel.topRecommendation
        val upcomingStops = intel.upcomingStops.take(3)

        return when {
            q.contains("sleep") || q.contains("nap") || q.contains("rest") || q.contains("pull over") -> {
                val sleepScenarios = intel.scenarios.filter {
                    it.type == ScenarioType.SLEEP_AT_STOP || it.type == ScenarioType.PULL_OVER_WAIT
                }
                val bestStop = sleepScenarios.firstOrNull() ?: top
                val stopList = upcomingStops.joinToString("; ") {
                    "${it.name} in ${it.distanceAheadMiles.roundToInt()} mi (${it.overnightRule.stateCode}: ${it.overnightRule.status.name.lowercase().replace('_', ' ')})"
                }.ifBlank { "No stops cached yet" }
                "${bestStop.headline} ${bestStop.rationale} Upcoming stops: $stopList."
            }
            q.contains("storm") || q.contains("weather") || q.contains("wind") || q.contains("ice") || q.contains("snow") -> {
                val worst = intel.timeline.maxByOrNull { it.stormSeverityScore }
                val alertsText = if (intel.activeAlerts.isNotEmpty()) {
                    "Active NWS alerts: " + intel.activeAlerts.take(2).joinToString("; ") { it.event } + ". "
                } else ""
                val worstText = if (worst != null) {
                    "Highest risk around mile ${worst.samplePoint.cumulativeMiles.roundToInt()} at ${worst.localTimeFormatted} (${worst.timeZoneAbbr}): score ${worst.stormSeverityScore}/100, tags: ${worst.hazardTags.joinToString().ifBlank { "clear" }}."
                } else ""
                "$alertsText$worstText ${top.headline}"
            }
            q.contains("chicago") || q.contains("city") || q.contains("rush") -> {
                val metroPoints = intel.timeline.filter { !it.metroStatus.isNullOrBlank() }
                if (metroPoints.isNotEmpty()) {
                    "Metro timing on current pace: " + metroPoints.joinToString("; ") { it.metroStatus.orEmpty() } + ". ${top.headline}"
                } else {
                    "No flagged metro windows on your remaining route. ${top.headline}"
                }
            }
            q.contains("fuel") || q.contains("gas") -> {
                if (intel.fuelWarnings.isNotEmpty()) {
                    intel.fuelWarnings.joinToString(" ")
                } else {
                    val lastFuel = intel.timeline.lastOrNull()?.fuelRemainingMiles?.roundToInt() ?: 0
                    "Fuel looks healthy for the next stretch (~$lastFuel mi reserve at end of modeled segment)."
                }
            }
            q.contains("scanner") || q.contains("police") -> {
                intel.scannerLawWarning ?: "Open the Scanner & Setup tab to scan nearby OpenMHz public safety and DOT feeds."
            }
            else -> {
                "At ${intel.telemetry.speedMph.roundToInt()} mph heading ${intel.telemetry.cardinalHeading}: ${top.headline} ${top.rationale}"
            }
        }
    }
}
