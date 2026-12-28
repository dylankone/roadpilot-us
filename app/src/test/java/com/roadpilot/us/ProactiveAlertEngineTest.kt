package com.roadpilot.us

import com.roadpilot.us.domain.alerts.ProactiveAlertEngine
import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.NwsAlert
import com.roadpilot.us.domain.model.OptimizationScenario
import com.roadpilot.us.domain.model.OvernightRule
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.StopType
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.model.TripIntelligence
import com.roadpilot.us.domain.model.TripRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProactiveAlertEngineTest {

    @Test
    fun deduplicatesNwsAlertsAndSpeaksNewStormRecommendationChanges() {
        val engine = ProactiveAlertEngine()
        val stopA = makeStop("stop_a", "Love's #1", 45.0)
        val stopB = makeStop("stop_b", "Pilot #2", 85.0)
        val alert = NwsAlert(
            id = "nws_1",
            event = "Winter Storm Warning",
            severity = "Severe",
            urgency = "Expected",
            headline = "Heavy snow expected along I-80",
            description = "6-10 inches",
            areaDesc = "Eastern IA",
        )

        val intel1 = makeIntel(
            alerts = listOf(alert),
            recType = ScenarioType.SLEEP_AT_STOP,
            stop = stopA,
            waitMin = 240,
            peakScore = 72,
        )

        val first = engine.evaluate(intel1, nowMs = 1_000_000L)
        assertTrue(first.any { it.contains("Winter Storm Warning") })
        assertTrue(first.any { it.contains("Love's #1") })

        // Repeat tick 30s later with same state -> silent
        val repeat = engine.evaluate(intel1, nowMs = 1_030_000L)
        assertEquals(0, repeat.size)

        // New recommendation stop -> speaks again without repeating NWS alert
        val intel2 = makeIntel(
            alerts = listOf(alert),
            recType = ScenarioType.SLEEP_AT_STOP,
            stop = stopB,
            waitMin = 240,
            peakScore = 72,
        )
        val changed = engine.evaluate(intel2, nowMs = 1_060_000L)
        assertEquals(1, changed.size)
        assertTrue(changed[0].contains("Pilot #2"))
    }

    @Test
    fun announcesApproachingStopAndScannerLawOnce() {
        val engine = ProactiveAlertEngine()
        val closeStop = makeStop("stop_close", "Iowa 80 TA", 12.0)

        val intel = makeIntel(
            alerts = emptyList(),
            recType = ScenarioType.PULL_OVER_WAIT,
            stop = closeStop,
            waitMin = 120,
            peakScore = 55,
            scannerLaw = "New York restricts mobile police scanners.",
        )

        val spoken = engine.evaluate(intel, nowMs = 2_000_000L)
        assertTrue(spoken.any { it.contains("Approaching recommended stop, Iowa 80 TA, in 12 miles.") })
        assertTrue(spoken.any { it.contains("New York restricts mobile police scanners") })

        val second = engine.evaluate(intel, nowMs = 2_010_000L)
        assertTrue(second.isEmpty())
    }

    private fun makeStop(id: String, name: String, aheadMiles: Double) = RestStop(
        id = id,
        name = name,
        type = StopType.TRUCK_STOP,
        lat = 41.6,
        lon = -90.6,
        stateCode = "IA",
        mileAlongRoute = 140.0,
        distanceAheadMiles = aheadMiles,
        hasFuel = true,
        hasFood = true,
        hasShowers = true,
        overnightRule = OvernightRule("IA", OvernightStatus.ALLOWED, 24, "24h Travel Center"),
    )

    private fun makeIntel(
        alerts: List<NwsAlert>,
        recType: ScenarioType,
        stop: RestStop?,
        waitMin: Int,
        peakScore: Int,
        scannerLaw: String? = null,
    ): TripIntelligence {
        val rec = OptimizationScenario(
            id = "rec",
            type = recType,
            title = "Plan",
            headline = if (stop != null) "Stop at ${stop.name}" else "Keep driving",
            rationale = "Dodges storm.",
            stopTarget = stop,
            waitMinutes = waitMin,
            peakStormScore = peakScore,
            hitsDeadline = true,
        )
        return TripIntelligence(
            generatedAtEpochMs = 1_000_000L,
            telemetry = TelemetrySnapshot(),
            route = TripRoute("A", "B", 500.0, 420.0, listOf(LatLon(41.5, -93.6)), emptyList()),
            timeline = emptyList(),
            activeAlerts = alerts,
            upcomingStops = listOfNotNull(stop),
            topRecommendation = rec,
            scenarios = listOf(rec),
            fuelWarnings = emptyList(),
            mountainPassWarnings = emptyList(),
            scannerLawWarning = scannerLaw,
        )
    }
}
