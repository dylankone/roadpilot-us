package com.roadpilot.us

import com.roadpilot.us.auto.CarPoiMode
import com.roadpilot.us.auto.RoadPilotCarStateStore
import com.roadpilot.us.data.network.FoodClient
import com.roadpilot.us.data.network.FuelClient
import com.roadpilot.us.data.network.RestAreaClient
import com.roadpilot.us.domain.alerts.ProactiveAlertEngine
import com.roadpilot.us.domain.model.FoodCategory
import com.roadpilot.us.domain.model.FuelStation
import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.util.AutoSyncPolicy
import com.roadpilot.us.domain.model.OptimizationScenario
import com.roadpilot.us.domain.model.OvernightRule
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.RoadIncident
import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.StopType
import com.roadpilot.us.domain.model.SurveillanceCamera
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.model.TripIntelligence
import com.roadpilot.us.domain.model.TripRoute
import com.roadpilot.us.ui.RoadPilotUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAndAutoFeatureTest {

    @Test
    fun proactiveAlertEngineOmitsScannerLawWhenDisabled() {
        val stop = RestStop(
            id = "s1",
            name = "Love's #42",
            type = StopType.TRUCK_STOP,
            lat = 42.9,
            lon = -76.5,
            stateCode = "NY",
            mileAlongRoute = 100.0,
            distanceAheadMiles = 10.0,
            hasFuel = true,
            hasFood = true,
            hasShowers = true,
            overnightRule = OvernightRule("NY", OvernightStatus.ALLOWED, 24, "Allowed"),
        )
        val rec = OptimizationScenario(
            id = "rec",
            type = ScenarioType.PULL_OVER_WAIT,
            title = "Wait",
            headline = "Stop at Love's #42",
            rationale = "Avoid sleet.",
            stopTarget = stop,
            waitMinutes = 120,
            peakStormScore = 60,
            hitsDeadline = true,
        )
        val intel = TripIntelligence(
            generatedAtEpochMs = 1_000_000L,
            telemetry = TelemetrySnapshot(),
            route = TripRoute("A", "B", 200.0, 200.0, listOf(LatLon(42.5, -77.0)), emptyList()),
            timeline = emptyList(),
            activeAlerts = emptyList(),
            upcomingStops = listOf(stop),
            topRecommendation = rec,
            scenarios = listOf(rec),
            fuelWarnings = emptyList(),
            mountainPassWarnings = emptyList(),
            scannerLawWarning = "New York restricts mobile police scanners.",
        )

        val phoneEngine = ProactiveAlertEngine()
        val phoneSpoken = phoneEngine.evaluate(intel, nowMs = 1_000_000L, includeScannerLawAlerts = false)
        assertFalse(phoneSpoken.any { it.contains("scanners") })
        assertTrue(phoneSpoken.any { it.contains("Love's #42") })

        val tabletEngine = ProactiveAlertEngine()
        val tabletSpoken = tabletEngine.evaluate(intel, nowMs = 1_000_000L, includeScannerLawAlerts = true)
        assertTrue(tabletSpoken.any { it.contains("New York restricts mobile police scanners") })
    }

    @Test
    fun carStateStoreBuildPoiEntriesFiltersInvalidSortsAndCaps() {
        val incidents = listOf(
            RoadIncident(id = "bad", type = "ROAD_CLOSED", roadName = "Bad Rd", description = "Unknown", lat = 0.0, lon = 0.0, distanceMiles = 2.0, isFullClosure = true),
            RoadIncident(id = "c1", type = "CONSTRUCTION", roadName = "I-80", description = "Lane closed", lat = 41.6, lon = -93.6, distanceMiles = 18.0, isFullClosure = false),
            RoadIncident(id = "c2", type = "ROAD_CLOSED", roadName = "I-35", description = "Bridge closed", lat = 41.7, lon = -93.5, distanceMiles = 9.0, isFullClosure = true),
        )
        val cameras = listOf(
            SurveillanceCamera(id = "cam1", type = "Flock Safety ALPR", operatorName = "PD", lat = 41.61, lon = -93.61, distanceMiles = 4.5),
            SurveillanceCamera(id = "cam2", type = "Speed Camera", operatorName = "DOT", lat = 41.62, lon = -93.62, distanceMiles = 1.2),
        )
        val stops = (1..8).map { i ->
            RestStop(
                id = "st_$i",
                name = "Stop $i",
                type = StopType.TRUCK_STOP,
                lat = 41.5 + i * 0.01,
                lon = -93.6,
                stateCode = "IA",
                mileAlongRoute = i * 10.0,
                distanceAheadMiles = (100 - i * 5).toDouble(),
                hasFuel = true,
                hasFood = true,
                hasShowers = true,
                overnightRule = OvernightRule("IA", OvernightStatus.ALLOWED, 24, "24h"),
            )
        }
        val fuel = listOf(
            FuelStation("f1", "Pilot", "Pilot", 41.65, -93.65, "IA", 8.0, true, true, 3.19, 3.69, "Est"),
            FuelStation("f2", "Love's", "Love's", 41.63, -93.63, "IA", 3.5, true, true, 3.09, 3.59, "Est"),
        )

        val state = RoadPilotUiState(
            roadIncidents = incidents,
            surveillanceCameras = cameras,
            freeDriveStops = stops,
            nearbyFuelStations = fuel,
        )
        RoadPilotCarStateStore.publish(state)
        assertEquals(2, RoadPilotCarStateStore.uiState.value.nearbyFuelStations.size)

        val closureEntries = RoadPilotCarStateStore.buildPoiEntries(state, CarPoiMode.CLOSURES)
        assertEquals(2, closureEntries.size)
        assertEquals("c2", closureEntries[0].id) // Full closure + closest prioritized

        val camEntries = RoadPilotCarStateStore.buildPoiEntries(state, CarPoiMode.CAMERAS)
        assertEquals(2, camEntries.size)
        assertEquals("cam2", camEntries[0].id)

        val stopEntries = RoadPilotCarStateStore.buildPoiEntries(state, CarPoiMode.STOPS, maxItems = 6)
        assertEquals(6, stopEntries.size)
        assertEquals("st_8", stopEntries[0].id) // 60 mi < 95 mi

        val fuelEntries = RoadPilotCarStateStore.buildPoiEntries(state, CarPoiMode.FUEL)
        assertEquals(2, fuelEntries.size)
        assertEquals("f2", fuelEntries[0].id)
        assertTrue(fuelEntries[0].subtitle.contains("$3.09"))
    }

    @Test
    fun fuelClientParsesArcGisAndFiltersIndustrialPlantsAndDuplicates() {
        val sampleJson = """
            {
              "candidates": [
                {
                  "address": "Jim Bridger Power Plant",
                  "location": { "x": -108.786, "y": 41.737 },
                  "attributes": { "PlaceName": "Jim Bridger Power Plant", "Place_addr": "Point Of Rocks, Wyoming", "RegionAbbr": "WY" }
                },
                {
                  "address": "Pilot Flying J",
                  "location": { "x": -107.9789, "y": 41.6741 },
                  "attributes": { "PlaceName": "Pilot Flying J", "Place_addr": "Wamsutter, Wyoming, 82336", "RegionAbbr": "WY" }
                },
                {
                  "address": "Love's Travel Stops and Country Stores",
                  "location": { "x": -107.9829, "y": 41.6756 },
                  "attributes": { "PlaceName": "Love's Travel Stops and Country Stores", "Place_addr": "314 Kelly Rd, Wamsutter, Wyoming, 82336", "RegionAbbr": "WY" }
                },
                {
                  "address": "ConocoPhillips",
                  "location": { "x": -107.9790, "y": 41.6728 },
                  "attributes": { "PlaceName": "ConocoPhillips", "Place_addr": "Wamsutter, Wyoming, 82336", "RegionAbbr": "WY" }
                },
                {
                  "address": "Wamsutter Conoco Services",
                  "location": { "x": -107.9790, "y": 41.6728 },
                  "attributes": { "PlaceName": "Wamsutter Conoco Services", "Place_addr": "Wamsutter, Wyoming, 82336", "RegionAbbr": "WY" }
                }
              ]
            }
        """.trimIndent()

        val parsed = FuelClient.parseArcGisFuelJson(sampleJson, refLat = 41.65, refLon = -108.00, stateHint = "")
        // Power plant filtered out, Conoco duplicate within 0.06 mi deduped -> 3 stations
        assertEquals(3, parsed.size)
        assertFalse(parsed.any { it.name.contains("Power Plant") })
        val loves = parsed.first { it.name.contains("Love's") }
        assertEquals("WY", loves.stateCode)
        assertTrue(loves.is24Hours)
        assertTrue(loves.hasDiesel)
        assertEquals("314 Kelly Rd, Wamsutter, Wyoming, 82336", loves.address)
    }

    @Test
    fun fuelClientParsesNominatimFallbackJson() {
        val sampleJson = """
            [
              {
                "osm_id": 898500442,
                "lat": "41.5260007",
                "lon": "-93.6011373",
                "name": "Hy-Vee Gas",
                "address": {
                  "amenity": "Hy-Vee Gas",
                  "road": "East Army Post Road",
                  "city": "Des Moines",
                  "ISO3166-2-lvl4": "US-IA"
                }
              },
              {
                "osm_id": 1028212134,
                "lat": "41.6005342",
                "lon": "-93.6261655",
                "name": "QuikTrip",
                "address": {
                  "road": "University Avenue",
                  "city": "Des Moines",
                  "ISO3166-2-lvl4": "US-IA"
                }
              }
            ]
        """.trimIndent()

        val parsed = FuelClient.parseNominatimFuelJson(sampleJson, refLat = 41.5868, refLon = -93.6250, stateHint = "")
        assertEquals(2, parsed.size)
        assertEquals("QuikTrip", parsed[0].name)
        assertEquals("IA", parsed[0].stateCode)
        assertEquals("University Avenue, Des Moines", parsed[0].address)
        assertTrue(parsed[0].is24Hours)
    }

    @Test
    fun restAreaClientParsesArcGisAndNominatimStops() {
        val arcJson = """
            {
              "candidates": [
                {
                  "address": "Mitchellville Rest Area Eastbound",
                  "location": { "x": -93.3946, "y": 41.6797 },
                  "attributes": { "Type": "Rest Area", "PlaceName": "Mitchellville Rest Area Eastbound", "Place_addr": "Mitchellville, Iowa, 50169", "RegionAbbr": "IA" }
                },
                {
                  "address": "Adair",
                  "location": { "x": -94.5616, "y": 41.4960 },
                  "attributes": { "Type": "Rest Area", "PlaceName": "Adair", "Place_addr": "Casey, Iowa, 50048", "RegionAbbr": "IA" }
                },
                {
                  "address": "Love's Corporate Headquarters",
                  "location": { "x": -97.6, "y": 35.5 },
                  "attributes": { "Type": "Business", "PlaceName": "Love's Corporate Headquarters", "Place_addr": "Oklahoma City, Oklahoma", "RegionAbbr": "OK" }
                }
              ]
            }
        """.trimIndent()

        val arcParsed = RestAreaClient.parseArcGisRestStopsJson(arcJson, forcedType = StopType.STATE_REST_AREA)
        assertEquals(2, arcParsed.size)
        assertEquals("Mitchellville Rest Area Eastbound", arcParsed[0].name)
        assertEquals(StopType.STATE_REST_AREA, arcParsed[0].stopType)
        assertEquals("Adair Rest Area (Casey, IA)", arcParsed[1].name)

        val truckJson = """
            {
              "candidates": [
                {
                  "address": "Love's Travel Stop",
                  "location": { "x": -92.9977, "y": 41.6802 },
                  "attributes": { "Type": "Weigh Station", "PlaceName": "Love's Travel Stop", "Place_addr": "4400 S 22nd Ave E, Newton, Iowa, 50208", "RegionAbbr": "IA" }
                }
              ]
            }
        """.trimIndent()
        val truckParsed = RestAreaClient.parseArcGisRestStopsJson(truckJson, forcedType = StopType.TRUCK_STOP, forcedBrand = "Love's")
        assertEquals(1, truckParsed.size)
        assertEquals(StopType.TRUCK_STOP, truckParsed[0].stopType)
        assertEquals("Love's Travel Stop (Newton, IA)", truckParsed[0].name)

        val nomJson = """
            [
              {
                "osm_id": 1092244378,
                "lat": "41.0139986",
                "lon": "-93.7947228",
                "name": "Osceola Rest Area - Northbound",
                "address": { "road": "I 35", "town": "Osceola", "ISO3166-2-lvl4": "US-IA" }
              },
              {
                "osm_id": 506497572,
                "lat": "41.6936365",
                "lon": "-91.6830941",
                "name": "",
                "address": { "road": "I 80", "town": "Tiffin", "ISO3166-2-lvl4": "US-IA" }
              }
            ]
        """.trimIndent()
        val nomParsed = RestAreaClient.parseNominatimRestStopsJson(nomJson)
        assertEquals(2, nomParsed.size)
        assertEquals("Osceola Rest Area - Northbound", nomParsed[0].name)
        assertEquals("I 80 Rest Area (Tiffin, IA)", nomParsed[1].name)
        assertEquals("IA", nomParsed[1].stateCode)
    }

    @Test
    fun foodClientClassifiesRestaurantsVsFastFoodAndPicksRandomWithoutRepeat() {
        val sampleJson = """
            {
              "candidates": [
                {
                  "address": "Potbelly Sandwich Works",
                  "location": { "x": -93.6251, "y": 41.5866 },
                  "attributes": { "Type": "Fast Food", "PlaceName": "Potbelly Sandwich Works", "Place_addr": "604 Locust St, Des Moines, IA", "RegionAbbr": "IA" }
                },
                {
                  "address": "801 Chophouse",
                  "location": { "x": -93.6285, "y": 41.5875 },
                  "attributes": { "Type": "Fast Food", "PlaceName": "801 Chophouse", "Place_addr": "801 Grand Ave, Des Moines, IA", "RegionAbbr": "IA" }
                },
                {
                  "address": "Tupelo Honey",
                  "location": { "x": -93.6261, "y": 41.5877 },
                  "attributes": { "Type": "Restaurant", "PlaceName": "Tupelo Honey", "Place_addr": "665 Grand Ave, Des Moines, IA", "RegionAbbr": "IA" }
                },
                {
                  "address": "Jimmy John's",
                  "location": { "x": -93.6333, "y": 41.5849 },
                  "attributes": { "Type": "Fast Food", "PlaceName": "Jimmy John's", "Place_addr": "1230 Locust St, Des Moines, IA", "RegionAbbr": "IA" }
                }
              ]
            }
        """.trimIndent()

        val parsed = FoodClient.parseArcGisFoodJson(
            body = sampleJson,
            refLat = 41.5868,
            refLon = -93.6250,
            defaultCategory = FoodCategory.FAST_FOOD,
        )
        assertEquals(4, parsed.size)
        val chophouse = parsed.first { it.name == "801 Chophouse" }
        assertEquals(FoodCategory.RESTAURANT, chophouse.category)
        val tupelo = parsed.first { it.name == "Tupelo Honey" }
        assertEquals(FoodCategory.RESTAURANT, tupelo.category)
        val jj = parsed.first { it.name == "Jimmy John's" }
        assertEquals(FoodCategory.FAST_FOOD, jj.category)

        val secondRestaurant = FoodClient.pickRandomFood(parsed, FoodCategory.RESTAURANT, excludeId = chophouse.id)
        assertEquals(tupelo.id, secondRestaurant?.id)
        val secondFast = FoodClient.pickRandomFood(parsed, FoodCategory.FAST_FOOD, excludeId = jj.id)
        assertEquals("Potbelly Sandwich Works", secondFast?.name)
    }

    @Test
    fun autoSyncPolicyRespectsCooldownDistanceAndIntervalInAllModes() {
        // Guarded when disabled or busy or inside cooldown (even at huge distance/time)
        assertFalse(AutoSyncPolicy.shouldRunNearbySync(enabled = false, isCurrentlyLoading = false, movedMiles = 500.0, elapsedMs = 86_400_000L))
        assertFalse(AutoSyncPolicy.shouldRunCorridorSync(enabled = false, isCurrentlyRefreshing = false, movedMiles = 500.0, elapsedMs = 86_400_000L))
        assertFalse(AutoSyncPolicy.shouldRunNearbySync(enabled = true, isCurrentlyLoading = true, movedMiles = 10.0, elapsedMs = 600_000L))
        assertFalse(AutoSyncPolicy.shouldRunNearbySync(enabled = true, isCurrentlyLoading = false, movedMiles = 5.0, elapsedMs = 20_000L))

        // Nearby triggers at 2 mi or 3 min
        assertTrue(AutoSyncPolicy.shouldRunNearbySync(enabled = true, isCurrentlyLoading = false, movedMiles = 2.1, elapsedMs = 40_000L))
        assertTrue(AutoSyncPolicy.shouldRunNearbySync(enabled = true, isCurrentlyLoading = false, movedMiles = 0.0, elapsedMs = 185_000L))
        assertFalse(AutoSyncPolicy.shouldRunNearbySync(enabled = true, isCurrentlyLoading = false, movedMiles = 1.2, elapsedMs = 90_000L))

        // Corridor triggers at 5 mi or 5 min
        assertTrue(AutoSyncPolicy.shouldRunCorridorSync(enabled = true, isCurrentlyRefreshing = false, movedMiles = 5.2, elapsedMs = 60_000L))
        assertTrue(AutoSyncPolicy.shouldRunCorridorSync(enabled = true, isCurrentlyRefreshing = false, movedMiles = 0.0, elapsedMs = 305_000L))
        assertFalse(AutoSyncPolicy.shouldRunCorridorSync(enabled = true, isCurrentlyRefreshing = false, movedMiles = 3.0, elapsedMs = 120_000L))

        // Readable sync age formatting
        assertEquals("Syncing...", AutoSyncPolicy.formatSyncAge(0L, 1_000_000L))
        assertEquals("just now", AutoSyncPolicy.formatSyncAge(980_000L, 1_000_000L))
        assertEquals("3m ago", AutoSyncPolicy.formatSyncAge(820_000L, 1_000_000L))
    }
}
