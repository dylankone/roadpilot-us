package com.roadpilot.us.domain.optimizer

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.CityTimingRule
import com.roadpilot.us.domain.model.HourlyWeatherSlot
import com.roadpilot.us.domain.model.NwsAlert
import com.roadpilot.us.domain.model.OptimizationScenario
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.RoutePoint
import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.StopType
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.model.TimelinePointEvaluation
import com.roadpilot.us.domain.model.TripConfig
import com.roadpilot.us.domain.model.TripIntelligence
import com.roadpilot.us.domain.model.TripRoute
import com.roadpilot.us.domain.model.WaypointWeather
import com.roadpilot.us.domain.util.GeoUtils
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure Kotlin time-shifted road-trip optimizer.
 * Projects exact arrival time at each route sample, matches forecasted weather and metro windows
 * for that future timestamp, and searches pace / pull-over / sleep options against deadline slack.
 */
class TripOptimizer {

    private val timeFormatter = DateTimeFormatter.ofPattern("EEE h:mm a")

    fun evaluateTimeline(
        nowEpochSec: Long,
        currentMile: Double,
        cruiseMph: Int,
        route: TripRoute,
        weatherBySample: Map<Int, WaypointWeather>,
        alerts: List<NwsAlert>,
        cityRules: List<CityTimingRule>,
        config: TripConfig,
        stopAtMile: Double? = null,
        waitSecondsAtStop: Long = 0L,
    ): List<TimelinePointEvaluation> {
        val effectiveSpeed = cruiseMph.coerceIn(35, config.maxLegalSpeedMph.coerceAtLeast(45))
        val remainingFuelStart = config.vehicleRangeMiles * (config.currentFuelPercent / 100.0)
        val evaluations = mutableListOf<TimelinePointEvaluation>()

        val upcomingSamples = route.samplePoints.filter { it.cumulativeMiles >= currentMile - 10.0 }
        val points = upcomingSamples.ifEmpty { route.samplePoints }

        for (pt in points) {
            val milesFromNow = (pt.cumulativeMiles - currentMile).coerceAtLeast(0.0)
            val drivingSeconds = ((milesFromNow / effectiveSpeed) * 3600.0).toLong()
            val addedWait = if (stopAtMile != null && pt.cumulativeMiles >= stopAtMile - 1.0) waitSecondsAtStop else 0L
            val etaSec = nowEpochSec + drivingSeconds + addedWait

            val weather = weatherBySample[pt.index]
            val tzId = weather?.timeZoneId?.takeIf { it.isNotBlank() } ?: pt.timeZoneId
            val zone = runCatching { ZoneId.of(tzId) }.getOrElse { ZoneId.of("America/Chicago") }
            val zdt = Instant.ofEpochSecond(etaSec).atZone(zone)
            val tzAbbr = zdt.format(DateTimeFormatter.ofPattern("zzz"))

            val slot = weather?.let { findClosestSlot(etaSec, it.hourlySlots) }
            val nearbyAlerts = alerts.filter { GeoUtils.milesBetween(pt.lat, pt.lon, it.lat, it.lon) <= 65.0 }

            val (severity, weatherTags) = scoreWeather(slot, nearbyAlerts)
            val tags = weatherTags.toMutableList()

            val metroEval = evaluateMetroAtPoint(pt, zdt, cityRules, config)
            if (metroEval.statusTag != null) {
                tags.add(metroEval.statusTag)
            }

            val isNight = isNightHour(zdt, weather)
            val isGlare = isSunGlareWindow(zdt, pt, route.samplePoints)
            if (isGlare) tags.add("Sun Glare")

            val fuelLeft = (remainingFuelStart - milesFromNow).coerceAtLeast(0.0)
            if (fuelLeft < 45.0) tags.add("Low Fuel")

            evaluations.add(
                TimelinePointEvaluation(
                    samplePoint = pt,
                    etaEpochSec = etaSec,
                    localTimeFormatted = zdt.format(timeFormatter),
                    timeZoneAbbr = tzAbbr,
                    weatherSlot = slot,
                    stormSeverityScore = severity,
                    hazardTags = tags.distinct(),
                    metroStatus = metroEval.statusDetail,
                    isNight = isNight,
                    isSunGlareWindow = isGlare,
                    fuelRemainingMiles = fuelLeft,
                )
            )
        }
        return evaluations
    }

    fun optimize(
        nowEpochSec: Long,
        telemetry: TelemetrySnapshot,
        route: TripRoute,
        weatherBySample: Map<Int, WaypointWeather>,
        alerts: List<NwsAlert>,
        restStops: List<RestStop>,
        cityRules: List<CityTimingRule>,
        config: TripConfig,
        currentStateCode: String = "",
        offlineCached: Boolean = false,
    ): TripIntelligence {
        val currentMile = GeoUtils.nearestRouteMile(telemetry.lat, telemetry.lon, route.samplePoints)
        val remainingMiles = (route.totalMiles - currentMile).coerceAtLeast(0.0)
        val defaultTargetSec = nowEpochSec + ((remainingMiles / config.preferredCruiseMph.coerceAtLeast(50)) * 3600.0).toLong() + 4 * 3600L
        val targetDeadlineSec = if (config.targetArrivalEpochMs > 0L) config.targetArrivalEpochMs / 1000L else defaultTargetSec

        val baseTimeline = evaluateTimeline(
            nowEpochSec = nowEpochSec,
            currentMile = currentMile,
            cruiseMph = config.preferredCruiseMph,
            route = route,
            weatherBySample = weatherBySample,
            alerts = alerts,
            cityRules = cityRules,
            config = config,
        )

        val baseMetro = scoreMetroTimeline(baseTimeline, cityRules, config)
        val baseArrival = baseTimeline.lastOrNull()?.etaEpochSec ?: nowEpochSec
        val baseSlackMin = ((targetDeadlineSec - baseArrival) / 60L).toInt()
        val basePeak = baseTimeline.maxOfOrNull { it.stormSeverityScore } ?: 0
        val baseExposure = baseTimeline.sumOf { it.stormSeverityScore }

        val keepDriving = OptimizationScenario(
            id = "keep_driving",
            type = ScenarioType.KEEP_DRIVING,
            title = "Keep Current Pace (${config.preferredCruiseMph} mph)",
            headline = if (basePeak >= 45) {
                "Driving straight through hits a ${severityLabel(basePeak)} storm cell (score $basePeak/100)."
            } else {
                "Clear to maintain ${config.preferredCruiseMph} mph — weather exposure stays low."
            },
            rationale = buildRationale(basePeak, baseSlackMin, baseMetro.summary),
            stopTarget = null,
            waitMinutes = 0,
            recommendedCruiseMph = config.preferredCruiseMph,
            projectedArrivalEpochSec = baseArrival,
            slackMinutes = baseSlackMin,
            peakStormScore = basePeak,
            totalExposureScore = baseExposure,
            metroScore = baseMetro.score,
            hitsDeadline = baseSlackMin >= 0,
        )

        val candidates = mutableListOf(keepDriving)

        // 1) Legal pace adjustment candidates (-5 mph slower, or +5 mph up to maxLegalSpeedMph)
        val slowerSpeed = (config.preferredCruiseMph - 5).coerceAtLeast(55)
        val fasterSpeed = (config.preferredCruiseMph + 5).coerceAtMost(config.maxLegalSpeedMph)
        for (spd in listOf(slowerSpeed, fasterSpeed).distinct()) {
            if (spd == config.preferredCruiseMph) continue
            val tl = evaluateTimeline(
                nowEpochSec = nowEpochSec,
                currentMile = currentMile,
                cruiseMph = spd,
                route = route,
                weatherBySample = weatherBySample,
                alerts = alerts,
                cityRules = cityRules,
                config = config,
            )
            val arr = tl.lastOrNull()?.etaEpochSec ?: nowEpochSec
            val slack = ((targetDeadlineSec - arr) / 60L).toInt()
            val peak = tl.maxOfOrNull { it.stormSeverityScore } ?: 0
            val exp = tl.sumOf { it.stormSeverityScore }
            val metro = scoreMetroTimeline(tl, cityRules, config)

            val verb = if (spd > config.preferredCruiseMph) "Speed up slightly to $spd mph" else "Ease pace to $spd mph"
            val reason = when {
                peak <= basePeak - 12 || exp < baseExposure - 20 ->
                    "$verb to stay inside a calmer weather window (reduces peak storm $basePeak -> $peak)."
                metro.score > baseMetro.score + 10 ->
                    "$verb to hit ${metro.summary} cleanly."
                else -> "$verb (within legal ${config.maxLegalSpeedMph} mph limit)."
            }
            candidates.add(
                OptimizationScenario(
                    id = "pace_$spd",
                    type = ScenarioType.PACE_ADJUST,
                    title = "$verb (Legal Cap ${config.maxLegalSpeedMph})",
                    headline = reason,
                    rationale = buildRationale(peak, slack, metro.summary),
                    stopTarget = null,
                    waitMinutes = 0,
                    recommendedCruiseMph = spd,
                    projectedArrivalEpochSec = arr,
                    slackMinutes = slack,
                    peakStormScore = peak,
                    totalExposureScore = exp,
                    metroScore = metro.score,
                    hitsDeadline = slack >= 0,
                )
            )
        }

        // 2) Pull over & Sleep options at upcoming stops (within next 260 miles)
        val aheadStops = restStops
            .filter { it.distanceAheadMiles in 3.0..260.0 }
            .sortedBy { it.distanceAheadMiles }
            .take(8)

        val waitDurationsHours = listOf(1, 2, 3, 4, 6, 8)
        for (stop in aheadStops) {
            for (hours in waitDurationsHours) {
                val waitSec = hours * 3600L
                val tl = evaluateTimeline(
                    nowEpochSec = nowEpochSec,
                    currentMile = currentMile,
                    cruiseMph = config.preferredCruiseMph,
                    route = route,
                    weatherBySample = weatherBySample,
                    alerts = alerts,
                    cityRules = cityRules,
                    config = config,
                    stopAtMile = stop.mileAlongRoute,
                    waitSecondsAtStop = waitSec,
                )
                val arr = tl.lastOrNull()?.etaEpochSec ?: nowEpochSec
                val slack = ((targetDeadlineSec - arr) / 60L).toInt()
                val peak = tl.maxOfOrNull { it.stormSeverityScore } ?: 0
                val exp = tl.sumOf { it.stormSeverityScore }
                val metro = scoreMetroTimeline(tl, cityRules, config)

                val overnightPenalty = computeOvernightRulePenalty(stop, hours)
                val type = if (hours >= 4) ScenarioType.SLEEP_AT_STOP else ScenarioType.PULL_OVER_WAIT
                val actionWord = if (hours >= 4) "Sleep ${hours}h" else "Wait ${hours}h"
                val stopDesc = "${stop.name} (${stop.distanceAheadMiles.roundToInt()} mi ahead)"

                val metroNote = if (metro.summary.isNotBlank()) " & hits ${metro.summary}" else ""
                val stormNote = if (basePeak - peak >= 15 || baseExposure - exp >= 30) {
                    "dodges storm (peak $basePeak -> $peak)"
                } else {
                    "weather stays ${severityLabel(peak).lowercase()}"
                }

                val ruleWarn = if (overnightPenalty > 0) " Note: ${stop.overnightRule.summary}" else ""

                candidates.add(
                    OptimizationScenario(
                        id = "stop_${stop.id}_${hours}h",
                        type = type,
                        title = "$actionWord at ${stop.name}",
                        headline = "$actionWord at $stopDesc — $stormNote$metroNote.",
                        rationale = "${buildRationale(peak, slack, metro.summary)}$ruleWarn",
                        stopTarget = stop,
                        waitMinutes = hours * 60,
                        recommendedCruiseMph = config.preferredCruiseMph,
                        projectedArrivalEpochSec = arr,
                        slackMinutes = slack,
                        peakStormScore = peak,
                        totalExposureScore = exp,
                        metroScore = metro.score - overnightPenalty,
                        hitsDeadline = slack >= 0,
                    )
                )
            }
        }

        // Rank scenarios using combined utility: deadline compliance, storm avoidance, metro alignment, minimal unnecessary stops
        val ranked = candidates.sortedByDescending { scoreScenarioUtility(it, keepDriving) }
        val top = ranked.firstOrNull() ?: keepDriving

        // Keep top diverse choices (Keep Driving + best Pace + top 4 stops)
        val diverseScenarios = buildList {
            add(keepDriving)
            ranked.firstOrNull { it.type == ScenarioType.PACE_ADJUST }?.let { add(it) }
            ranked.filter { it.type == ScenarioType.PULL_OVER_WAIT || it.type == ScenarioType.SLEEP_AT_STOP }
                .distinctBy { it.stopTarget?.id }
                .take(4)
                .forEach { add(it) }
        }.distinctBy { it.id }

        val fuelWarnings = collectFuelWarnings(currentMile, baseTimeline, config)
        val passWarnings = collectMountainPassWarnings(route.samplePoints, currentMile, baseTimeline)
        val resolvedState = currentStateCode.ifBlank { UsRoadKnowledge.stateBoundsEstimate(telemetry.lat, telemetry.lon) }
        val scannerLaw = UsRoadKnowledge.scannerLawWarningForState(resolvedState)
        val stateNote = UsRoadKnowledge.highFuelTaxStates[resolvedState]

        return TripIntelligence(
            generatedAtEpochMs = nowEpochSec * 1000L,
            telemetry = telemetry,
            route = route,
            timeline = baseTimeline,
            activeAlerts = alerts,
            upcomingStops = restStops.filter { it.distanceAheadMiles >= 0.0 }.sortedBy { it.distanceAheadMiles },
            topRecommendation = top,
            scenarios = diverseScenarios,
            fuelWarnings = fuelWarnings,
            mountainPassWarnings = passWarnings,
            scannerLawWarning = scannerLaw,
            stateTransitionNote = stateNote,
            offlineCached = offlineCached,
        )
    }

    private fun scoreScenarioUtility(s: OptimizationScenario, baseline: OptimizationScenario): Double {
        var utility = 0.0

        // Deadline compliance is paramount
        if (s.hitsDeadline) {
            utility += 200.0 + (s.slackMinutes.coerceAtMost(180) * 0.15)
        } else {
            // Penalize missing deadline proportional to minutes late
            utility -= 220.0 + abs(s.slackMinutes) * 1.5
        }

        // Storm avoidance reward (exposure + peak storm penalty)
        val exposureSaved = (baseline.totalExposureScore - s.totalExposureScore).toDouble()
        val peakSaved = (baseline.peakStormScore - s.peakStormScore).toDouble()
        utility += exposureSaved * 1.4 + peakSaved * 2.2
        utility -= s.peakStormScore * 0.9

        // Metro window alignment (e.g. Chicago 1 AM winter window)
        utility += s.metroScore * 2.0

        // Small friction penalty for stopping so we only recommend stopping when it actually helps weather/metro
        if (s.waitMinutes > 0) {
            utility -= 22.0 + (s.waitMinutes / 60.0) * 2.5
            // Prefer truck stops for 4h+ sleep
            if (s.waitMinutes >= 240 && s.stopTarget?.type == StopType.TRUCK_STOP) {
                utility += 18.0
            }
        }
        return utility
    }

    private fun computeOvernightRulePenalty(stop: RestStop, hours: Int): Int {
        if (stop.type == StopType.TRUCK_STOP || stop.type == StopType.TRAVEL_PLAZA) return 0
        val rule = stop.overnightRule
        return when (rule.status) {
            OvernightStatus.PROHIBITED -> if (hours >= 2) 60 else 15
            OvernightStatus.TIME_LIMITED -> {
                val max = rule.maxHours ?: 4
                if (hours > max) 45 else 0
            }
            OvernightStatus.ALLOWED -> 0
        }
    }

    private fun scoreWeather(slot: HourlyWeatherSlot?, alerts: List<NwsAlert>): Pair<Int, List<String>> {
        if (slot == null && alerts.isEmpty()) return 5 to emptyList()
        var score = 0
        val tags = mutableListOf<String>()

        if (slot != null) {
            when (slot.weatherCode) {
                in 95..99 -> { score += 55; tags.add("Thunderstorm") }
                in 71..77, 85, 86 -> { score += 42; tags.add("Snow") }
                56, 57, 66, 67 -> { score += 52; tags.add("Freezing Rain/Ice") }
                63, 65, 81, 82 -> { score += 30; tags.add("Heavy Rain") }
                51, 53, 55, 61, 80 -> { score += 16; tags.add("Rain") }
                45, 48 -> { score += 24; tags.add("Fog") }
            }
            if (slot.snowInches >= 0.35) { score += 25; tags.add("Heavy Snow Rate") }
            else if (slot.precipInches >= 0.25) { score += 18 }

            if (slot.windGustMph >= 50.0) { score += 32; tags.add("50+ mph Gusts") }
            else if (slot.windGustMph >= 35.0) { score += 16; tags.add("High Wind") }

            if (slot.visibilityMeters in 1.0..1600.0) { score += 22; tags.add("Low Visibility") }

            if (slot.tempF <= 32.0 && (slot.precipInches > 0.01 || slot.snowInches > 0.0)) {
                score += 18
                tags.add("Ice Risk (${slot.tempF.roundToInt()}°F)")
            }
        }

        for (a in alerts) {
            val sev = a.severity.lowercase()
            score += when {
                sev.contains("extreme") -> 45
                sev.contains("severe") -> 30
                else -> 15
            }
            tags.add(a.event)
        }

        return score.coerceIn(0, 100) to tags.distinct()
    }

    private data class MetroEval(
        val pointsDelta: Int,
        val statusTag: String?,
        val statusDetail: String?,
    )

    private fun evaluateMetroAtPoint(
        pt: RoutePoint,
        zdt: ZonedDateTime,
        cityRules: List<CityTimingRule>,
        config: TripConfig,
    ): MetroEval {
        val month = zdt.monthValue
        val hour = zdt.hour
        val isWinter = config.winterModeAuto && UsRoadKnowledge.isWinterMonth(month)

        for (rule in cityRules) {
            if (!rule.enabled) continue
            if (rule.winterOnly && !isWinter) continue
            if (GeoUtils.milesBetween(pt.lat, pt.lon, rule.lat, rule.lon) <= rule.radiusMiles) {
                val timeStr = zdt.format(DateTimeFormatter.ofPattern("h:mm a"))
                return when {
                    UsRoadKnowledge.isWithinHourWindow(hour, rule.preferredStartHour, rule.preferredEndHour) -> {
                        MetroEval(
                            pointsDelta = 35,
                            statusTag = "${rule.cityName} Optimal ($timeStr)",
                            statusDetail = "${rule.cityName} @ $timeStr — Optimal Window",
                        )
                    }
                    rule.avoidPeakWindows.any { UsRoadKnowledge.isWithinHourWindow(hour, it.startHour, it.endHour) } -> {
                        MetroEval(
                            pointsDelta = -32,
                            statusTag = "${rule.cityName} Rush/Avoid ($timeStr)",
                            statusDetail = "${rule.cityName} @ $timeStr — Peak Congestion",
                        )
                    }
                    else -> {
                        MetroEval(
                            pointsDelta = -5,
                            statusTag = "${rule.cityName} ($timeStr)",
                            statusDetail = "${rule.cityName} @ $timeStr — Standard",
                        )
                    }
                }
            }
        }
        return MetroEval(0, null, null)
    }

    private data class MetroSummary(val score: Int, val summary: String)

    private fun scoreMetroTimeline(
        timeline: List<TimelinePointEvaluation>,
        cityRules: List<CityTimingRule>,
        config: TripConfig,
    ): MetroSummary {
        var total = 0
        val matched = mutableListOf<String>()
        val seenCities = mutableSetOf<String>()
        for (item in timeline) {
            val detail = item.metroStatus ?: continue
            val cityName = detail.substringBefore(" @").trim()
            if (seenCities.add(cityName)) {
                matched.add(detail)
                total += when {
                    detail.contains("Optimal") -> 35
                    detail.contains("Peak") -> -32
                    else -> -4
                }
            }
        }
        return MetroSummary(total, matched.joinToString("; "))
    }

    private fun collectFuelWarnings(
        currentMile: Double,
        timeline: List<TimelinePointEvaluation>,
        config: TripConfig,
    ): List<String> {
        val warnings = mutableListOf<String>()
        val estRangeLeft = config.vehicleRangeMiles * (config.currentFuelPercent / 100.0)
        if (config.currentFuelPercent <= 22.0) {
            warnings.add("Tank at ${config.currentFuelPercent.roundToInt()}% (~${estRangeLeft.roundToInt()} mi left). Plan next fuel stop soon.")
        }
        for (pt in timeline) {
            for (gap in UsRoadKnowledge.findNearbyFuelGaps(pt.samplePoint.lat, pt.samplePoint.lon)) {
                val milesAhead = (pt.samplePoint.cumulativeMiles - currentMile).coerceAtLeast(0.0).roundToInt()
                warnings.add("In ~$milesAhead mi: ${gap.advisory}")
            }
        }
        return warnings.distinct().take(3)
    }

    private fun collectMountainPassWarnings(
        samplePoints: List<RoutePoint>,
        currentMile: Double,
        timeline: List<TimelinePointEvaluation>,
    ): List<String> {
        val warnings = mutableListOf<String>()
        for (eval in timeline) {
            val milesAhead = (eval.samplePoint.cumulativeMiles - currentMile).coerceAtLeast(0.0).roundToInt()
            for (pass in UsRoadKnowledge.findNearbyHazards(eval.samplePoint.lat, eval.samplePoint.lon)) {
                val tempNote = eval.weatherSlot?.let { " (Forecast ${it.tempF.roundToInt()}°F, gusts ${it.windGustMph.roundToInt()} mph)" } ?: ""
                warnings.add("~$milesAhead mi ahead — ${pass.name}: ${pass.advisory}$tempNote")
            }
        }
        return warnings.distinct().take(4)
    }

    private fun findClosestSlot(etaEpochSec: Long, slots: List<HourlyWeatherSlot>): HourlyWeatherSlot? {
        if (slots.isEmpty()) return null
        return slots.minByOrNull { abs(it.epochSeconds - etaEpochSec) }
    }

    private fun isNightHour(zdt: ZonedDateTime, weather: WaypointWeather?): Boolean {
        if (weather?.sunriseEpochSec != null && weather.sunsetEpochSec != null) {
            val sec = zdt.toEpochSecond()
            // Compare time-of-day offsets roughly using hour
            val sunriseH = Instant.ofEpochSecond(weather.sunriseEpochSec).atZone(zdt.zone).hour
            val sunsetH = Instant.ofEpochSecond(weather.sunsetEpochSec).atZone(zdt.zone).hour
            return zdt.hour < sunriseH || zdt.hour >= sunsetH
        }
        return zdt.hour < 6 || zdt.hour >= 18
    }

    private fun isSunGlareWindow(zdt: ZonedDateTime, pt: RoutePoint, allPoints: List<RoutePoint>): Boolean {
        val idx = allPoints.indexOfFirst { it.index == pt.index }
        if (idx < 0 || idx >= allPoints.lastIndex) return false
        val next = allPoints[idx + 1]
        val bearing = GeoUtils.bearingDegrees(pt.lat, pt.lon, next.lat, next.lon)
        val heading = GeoUtils.cardinalHeading(bearing)
        val isMorning = zdt.hour in 6..8
        val isLateAfternoon = zdt.hour in 16..18
        return (isMorning && heading in listOf("E", "NE", "SE")) ||
            (isLateAfternoon && heading in listOf("W", "NW", "SW"))
    }

    private fun severityLabel(score: Int): String = when {
        score >= 70 -> "Severe"
        score >= 45 -> "Moderate-Heavy"
        score >= 25 -> "Light-Moderate"
        else -> "Low"
    }

    private fun buildRationale(peakScore: Int, slackMin: Int, metroSummary: String): String {
        val deadlinePart = if (slackMin >= 0) {
            "Arrives ${slackMin / 60}h ${slackMin % 60}m before deadline."
        } else {
            val late = abs(slackMin)
            "Runs ${late / 60}h ${late % 60}m past target deadline."
        }
        val metroPart = if (metroSummary.isNotBlank()) " Metro: $metroSummary." else ""
        return "Peak storm risk $peakScore/100. $deadlinePart$metroPart"
    }
}
