package com.roadpilot.us

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.HourlyWeatherSlot
import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.OvernightRule
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.RoutePoint
import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.StopType
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.model.TripConfig
import com.roadpilot.us.domain.model.TripRoute
import com.roadpilot.us.domain.model.WaypointWeather
import com.roadpilot.us.domain.optimizer.TripOptimizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class TripOptimizerTest {

    private val optimizer = TripOptimizer()

    @Test
    fun recommendsSleepingAtTruckStopToDodgeStormAndHitChicago1AmWinterWindow() {
        // Start at 2:00 PM Chicago time in December (winter) at mile 0 (Des Moines area),
        // heading toward Chicago (mile 280) and Cleveland (mile 560).
        // Straight through hits Chicago at 6:00 PM (peak rush + heavy snow squall);
        // Sleeping 7 hours at a 24h Truck Stop at mile 140 lets squall pass AND hits Chicago around 1:00 AM!
        val startZdt = ZonedDateTime.of(2026, 12, 12, 14, 0, 0, 0, ZoneId.of("America/Chicago"))
        val nowSec = startZdt.toEpochSecond()

        val samples = listOf(
            RoutePoint(0, 41.5868, -93.6250, 0.0, 0.0, timeZoneId = "America/Chicago"),
            RoutePoint(1, 41.6100, -90.6000, 140.0, 120.0, timeZoneId = "America/Chicago"),
            RoutePoint(2, 41.8781, -87.6298, 280.0, 240.0, timeZoneId = "America/Chicago"),
            RoutePoint(3, 41.4993, -81.6944, 560.0, 480.0, timeZoneId = "America/New_York"),
        )
        val route = TripRoute(
            originLabel = "Des Moines, IA",
            destinationLabel = "Cleveland, OH",
            totalMiles = 560.0,
            totalBaselineMinutes = 480.0,
            polylinePoints = samples.map { LatLon(it.lat, it.lon) },
            samplePoints = samples,
        )

        // Chicago at 6 PM (now + 4h): severe snowstorm; by 1 AM (now + 11h): calm & clear
        val weatherMap = mapOf(
            0 to WaypointWeather(0, samples[0].lat, samples[0].lon, "America/Chicago", hourlySlots = listOf(
                clearSlot(nowSec), clearSlot(nowSec + 3600 * 4), clearSlot(nowSec + 3600 * 11)
            )),
            1 to WaypointWeather(1, samples[1].lat, samples[1].lon, "America/Chicago", hourlySlots = listOf(
                clearSlot(nowSec + 3600 * 2), clearSlot(nowSec + 3600 * 9)
            )),
            2 to WaypointWeather(2, samples[2].lat, samples[2].lon, "America/Chicago", hourlySlots = listOf(
                stormSlot(nowSec + 3600 * 4), // 6 PM rush + blizzard
                clearSlot(nowSec + 3600 * 11), // 1 AM clear
            )),
            3 to WaypointWeather(3, samples[3].lat, samples[3].lon, "America/New_York", hourlySlots = listOf(
                stormSlot(nowSec + 3600 * 8),
                clearSlot(nowSec + 3600 * 14),
            )),
        )

        val stateRestArea = RestStop(
            id = "il_rest",
            name = "IL Time-Limited Rest Area",
            type = StopType.STATE_REST_AREA,
            lat = 41.61,
            lon = -90.65,
            stateCode = "IL",
            mileAlongRoute = 135.0,
            distanceAheadMiles = 135.0,
            hasFuel = false,
            hasFood = false,
            hasShowers = false,
            overnightRule = OvernightRule("IL", OvernightStatus.TIME_LIMITED, 3, "IL 3h max"),
        )
        val truckStop = RestStop(
            id = "iowa80",
            name = "Iowa 80 TA Truck Stop",
            type = StopType.TRUCK_STOP,
            lat = 41.61,
            lon = -90.60,
            stateCode = "IA",
            mileAlongRoute = 140.0,
            distanceAheadMiles = 140.0,
            hasFuel = true,
            hasFood = true,
            hasShowers = true,
            overnightRule = OvernightRule("IA", OvernightStatus.ALLOWED, 24, "24h Travel Center"),
        )

        val config = TripConfig(
            preferredCruiseMph = 70,
            maxLegalSpeedMph = 75,
            targetArrivalEpochMs = (nowSec + 18L * 3600L) * 1000L, // generous 18h deadline
        )

        val intel = optimizer.optimize(
            nowEpochSec = nowSec,
            telemetry = TelemetrySnapshot(lat = 41.5868, lon = -93.6250, speedMph = 70.0),
            route = route,
            weatherBySample = weatherMap,
            alerts = emptyList(),
            restStops = listOf(stateRestArea, truckStop),
            cityRules = UsRoadKnowledge.defaultCityTimingRules(),
            config = config,
            currentStateCode = "IA",
        )

        assertTrue(
            "Expected pull-over or sleep recommendation, got ${intel.topRecommendation.type}: ${intel.topRecommendation.headline}",
            intel.topRecommendation.type == ScenarioType.SLEEP_AT_STOP || intel.topRecommendation.type == ScenarioType.PULL_OVER_WAIT,
        )
        assertEquals("iowa80", intel.topRecommendation.stopTarget?.id)
        assertTrue(intel.topRecommendation.hitsDeadline)
        assertTrue(intel.topRecommendation.peakStormScore < 30)
    }

    @Test
    fun paceAdjustRespectsLegalSpeedCapAndFindsStormGap() {
        val nowSec = 1_765_500_000L
        val samples = listOf(
            RoutePoint(0, 41.0, -100.0, 0.0, 0.0, timeZoneId = "America/Chicago"),
            RoutePoint(1, 41.0, -96.5, 225.0, 190.0, timeZoneId = "America/Chicago"),
        )
        val route = TripRoute(
            originLabel = "A",
            destinationLabel = "B",
            totalMiles = 225.0,
            totalBaselineMinutes = 190.0,
            polylinePoints = samples.map { LatLon(it.lat, it.lon) },
            samplePoints = samples,
        )

        // At 70 mph, arrives at 3.21h -> hits storm at +3.2h; at 75 mph arrives at 3.0h -> clear slot!
        val weatherMap = mapOf(
            0 to WaypointWeather(0, 41.0, -100.0, "America/Chicago", hourlySlots = listOf(clearSlot(nowSec))),
            1 to WaypointWeather(1, 41.0, -96.5, "America/Chicago", hourlySlots = listOf(
                clearSlot(nowSec + 10800), // 3.0h
                stormSlot(nowSec + 12000), // 3.33h
            )),
        )

        val config = TripConfig(
            preferredCruiseMph = 70,
            maxLegalSpeedMph = 75,
            targetArrivalEpochMs = (nowSec + 3L * 3600L + 1800L) * 1000L, // tight 3.5h deadline
        )

        val intel = optimizer.optimize(
            nowEpochSec = nowSec,
            telemetry = TelemetrySnapshot(lat = 41.0, lon = -100.0, speedMph = 70.0),
            route = route,
            weatherBySample = weatherMap,
            alerts = emptyList(),
            restStops = emptyList(),
            cityRules = emptyList(),
            config = config,
        )

        assertTrue(intel.scenarios.any { it.type == ScenarioType.PACE_ADJUST && it.recommendedCruiseMph <= 75 })
        assertTrue(intel.topRecommendation.recommendedCruiseMph <= config.maxLegalSpeedMph)
    }

    private fun clearSlot(epoch: Long) = HourlyWeatherSlot(
        epochSeconds = epoch,
        tempF = 34.0,
        precipInches = 0.0,
        rainInches = 0.0,
        snowInches = 0.0,
        weatherCode = 1,
        windMph = 8.0,
        windGustMph = 14.0,
        visibilityMeters = 16000.0,
        freezingLevelFt = 3000.0,
    )

    private fun stormSlot(epoch: Long) = HourlyWeatherSlot(
        epochSeconds = epoch,
        tempF = 24.0,
        precipInches = 0.45,
        rainInches = 0.0,
        snowInches = 0.65,
        weatherCode = 95,
        windMph = 32.0,
        windGustMph = 54.0,
        visibilityMeters = 600.0,
        freezingLevelFt = 500.0,
    )
}
