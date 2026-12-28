package com.roadpilot.us

import com.roadpilot.us.data.network.CameraClient
import com.roadpilot.us.data.network.HttpClientProvider
import com.roadpilot.us.data.network.RoadIncidentClient
import com.roadpilot.us.data.network.RoutingClient
import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.SurveillanceCamera
import com.roadpilot.us.domain.util.CrosswindCalculator
import com.roadpilot.us.domain.util.DriveTimerTracker
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TruckDashUpgradesTest {

    @Test
    fun crosswindCalculatorHandlesLeftRightHeadAndSevere() {
        // Heading North (0), wind from West (270) -> Left crosswind (L->R)
        val left = CrosswindCalculator.calculate(25.0, 48.0, windFromDeg = 270.0, truckHeadingDeg = 0.0)
        assertEquals("Left", left.sideLabel)
        assertEquals("SEVERE", left.severity)
        assertTrue(left.crosswindMph > 45.0)

        // Heading North (0), wind from East (90) -> Right crosswind (R->L)
        val right = CrosswindCalculator.calculate(18.0, 22.0, windFromDeg = 90.0, truckHeadingDeg = 0.0)
        assertEquals("Right", right.sideLabel)
        assertEquals("MODERATE", right.severity)

        // Heading East (90), wind from East (90) -> Headwind
        val head = CrosswindCalculator.calculate(12.0, 15.0, windFromDeg = 90.0, truckHeadingDeg = 90.0)
        assertEquals("Head", head.sideLabel)
        assertEquals("LOW", head.severity)
    }

    @Test
    fun driveTimerTrackerTracksRollingBreakResetAndRecommendation() {
        val tracker = DriveTimerTracker()
        val s1 = tracker.onTick(speedMph = 65.0, elapsedSeconds = 9000L)
        assertTrue(s1.isRolling)
        assertEquals(9000L, s1.continuousDriveSeconds)
        assertTrue(s1.breakRecommended)

        // 15 minutes parked (< 10 mph) resets continuous stretch
        val s2 = tracker.onTick(speedMph = 0.0, elapsedSeconds = 900L)
        assertFalse(s2.isRolling)
        assertEquals(0L, s2.continuousDriveSeconds)
        assertEquals(9000L, s2.todayTotalDriveSeconds)
        assertFalse(s2.breakRecommended)
    }

    @Test
    fun cameraClientCountsCamerasNearAlternativeRoutes() {
        val cams = listOf(
            SurveillanceCamera("c1", "Flock Safety ALPR", "Flock", "", 41.600, -93.500, 5.0),
            SurveillanceCamera("c2", "Flock Safety ALPR", "Flock", "", 41.600, -93.200, 15.0),
        )
        val routeWithCams = listOf(LatLon(41.600, -93.600), LatLon(41.600, -93.100))
        val routeBypass = listOf(LatLon(41.750, -93.600), LatLon(41.750, -93.100))

        assertEquals(2, CameraClient.countCamerasNearPolyline(cams, routeWithCams))
        assertEquals(0, CameraClient.countCamerasNearPolyline(cams, routeBypass))
    }

    @Test
    fun roadIncidentClientParsesWzdxFullClosures() {
        val sampleWzdx = """
        {
          "type": "FeatureCollection",
          "features": [
            {
              "id": "evt_1",
              "type": "Feature",
              "geometry": { "type": "LineString", "coordinates": [[-93.60, 41.60], [-93.55, 41.60]] },
              "properties": {
                "vehicle_impact": "all-lanes-closed",
                "core_details": {
                  "road_names": ["I-80"],
                  "direction": "eastbound",
                  "description": "Road closed due to overturned semi"
                }
              }
            }
          ]
        }
        """.trimIndent()

        val parsed = RoadIncidentClient.parseWzdxGeoJson(
            jsonText = sampleWzdx,
            stateCode = "IA",
            refLat = 41.5868,
            refLon = -93.6250,
            maxMiles = 50.0,
        )
        assertEquals(1, parsed.size)
        assertTrue(parsed[0].isFullClosure)
        assertEquals("ROAD_CLOSURE", parsed[0].type)
        assertEquals("I-80", parsed[0].roadName)
    }

    @Test
    fun stateDotTrafficCamDirectoryReturnsValidUrls() {
        val (nameIa, urlIa) = UsRoadKnowledge.dotTrafficCamPortal("IA")
        assertTrue(nameIa.contains("Iowa"))
        assertTrue(urlIa.startsWith("https://"))

        val (nameCo, urlCo) = UsRoadKnowledge.dotTrafficCamPortal("CO")
        assertTrue(nameCo.contains("COtrip"))
        assertTrue(urlCo.startsWith("https://"))
    }

    @Test
    fun osrmNavStepsParserFormatsHighwayTurns() {
        val sampleRouteJson = """
        {
          "legs": [
            {
              "steps": [
                {
                  "distance": 1609.344,
                  "duration": 90.0,
                  "name": "East Hickman Road",
                  "ref": "I-80",
                  "maneuver": { "type": "depart", "modifier": "east", "location": [-93.625, 41.586] }
                },
                {
                  "distance": 804.672,
                  "duration": 45.0,
                  "name": "US Highway 65",
                  "ref": "US-65",
                  "exits": "142A",
                  "maneuver": { "type": "off ramp", "modifier": "right", "location": [-93.500, 41.600] }
                },
                {
                  "distance": 0.0,
                  "duration": 0.0,
                  "name": "",
                  "maneuver": { "type": "arrive", "location": [-93.480, 41.610] }
                }
              ]
            }
          ]
        }
        """.trimIndent()
        val obj = HttpClientProvider.json.parseToJsonElement(sampleRouteJson).jsonObject
        val steps = RoutingClient.parseOsrmNavSteps(obj)
        assertEquals(3, steps.size)
        assertTrue(steps[0].instruction.contains("I-80"))
        assertTrue(steps[1].instruction.contains("Exit 142A"))
        assertEquals(0.5, steps[1].distanceMiles, 0.01)
        assertEquals("Arrive at destination", steps[2].instruction)
    }
}
