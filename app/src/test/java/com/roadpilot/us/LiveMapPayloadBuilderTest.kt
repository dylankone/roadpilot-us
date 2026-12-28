package com.roadpilot.us

import com.roadpilot.us.domain.model.HourlyWeatherSlot
import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.OptimizationScenario
import com.roadpilot.us.domain.model.OvernightRule
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.RoutePoint
import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.StopType
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.model.TimelinePointEvaluation
import com.roadpilot.us.domain.model.TripIntelligence
import com.roadpilot.us.domain.model.TripRoute
import com.roadpilot.us.ui.LiveMapPayloadBuilder
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveMapPayloadBuilderTest {

    @Test
    fun downsamplesLargePolylineWhilePreservingFirstAndLastPoint() {
        val raw = (0..1000).map { LatLon(40.0 + it * 0.001, -90.0 + it * 0.001) }
        val sampled = LiveMapPayloadBuilder.downsamplePolyline(raw, maxPoints = 320)
        assertEquals(320, sampled.size)
        assertEquals(raw.first(), sampled.first())
        assertEquals(raw.last(), sampled.last())
    }

    @Test
    fun buildsPayloadHighlightingRecommendedStopAndCheckpointSeverity() {
        val recStop = RestStop(
            id = "iowa80",
            name = "Iowa 80 TA",
            type = StopType.TRUCK_STOP,
            lat = 41.61,
            lon = -90.60,
            stateCode = "IA",
            mileAlongRoute = 140.0,
            distanceAheadMiles = 80.0,
            hasFuel = true,
            hasFood = true,
            hasShowers = true,
            overnightRule = OvernightRule("IA", OvernightStatus.ALLOWED, 24, "24h Travel Center"),
        )
        val otherStop = recStop.copy(id = "other", name = "Other Stop", distanceAheadMiles = 35.0)
        val scenario = OptimizationScenario(
            id = "sleep_iowa80",
            type = ScenarioType.SLEEP_AT_STOP,
            title = "Sleep 4h",
            headline = "Sleep 4h at Iowa 80 TA",
            rationale = "Avoids storm",
            stopTarget = recStop,
            waitMinutes = 240,
            peakStormScore = 22,
        )
        val timeline = listOf(
            TimelinePointEvaluation(
                samplePoint = RoutePoint(0, 41.61, -90.60, 140.0, 120.0),
                etaEpochSec = 1_765_500_000L,
                localTimeFormatted = "Fri 6:00 PM",
                timeZoneAbbr = "CST",
                weatherSlot = HourlyWeatherSlot(1_765_500_000L, 28.0, 0.2, 0.0, 0.4, 73, 20.0, 42.0, 1200.0, 1000.0),
                stormSeverityScore = 68,
                hazardTags = listOf("Snow", "High Wind"),
                metroStatus = "Chicago @ 1:00 AM — Optimal Window",
            )
        )
        val intel = TripIntelligence(
            generatedAtEpochMs = 1_000L,
            telemetry = TelemetrySnapshot(lat = 41.58, lon = -93.62, speedMph = 70.0, cardinalHeading = "E"),
            route = TripRoute("Des Moines", "Chicago", 320.0, 270.0, listOf(LatLon(41.58, -93.62), LatLon(41.87, -87.63)), emptyList()),
            timeline = timeline,
            activeAlerts = emptyList(),
            upcomingStops = listOf(otherStop, recStop),
            topRecommendation = scenario,
            scenarios = listOf(scenario),
            fuelWarnings = emptyList(),
            mountainPassWarnings = emptyList(),
        )

        val payload = LiveMapPayloadBuilder.buildPayloadJson(intel, timeline, scenario)
        val checkpoints = payload["checkpoints"]!!.jsonArray
        assertEquals(1, checkpoints.size)
        assertEquals(68, checkpoints[0].jsonObject["severity"]!!.jsonPrimitive.int)

        val stops = payload["stops"]!!.jsonArray
        assertEquals(2, stops.size)
        assertTrue(!stops[0].jsonObject["recommended"]!!.jsonPrimitive.boolean)
        assertTrue(stops[1].jsonObject["recommended"]!!.jsonPrimitive.boolean)
    }
}
