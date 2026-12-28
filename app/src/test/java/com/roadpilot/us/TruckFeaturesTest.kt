package com.roadpilot.us

import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.CurrentTruckWeather
import com.roadpilot.us.domain.model.FuelStation
import com.roadpilot.us.domain.model.IncomingWeatherPoint
import com.roadpilot.us.domain.model.IncomingWeatherReport
import com.roadpilot.us.domain.model.OvernightRule
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.RadarDetectorAlert
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.StopType
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.util.GeoUtils
import com.roadpilot.us.radar.DriveSmarterBridgeService
import com.roadpilot.us.ui.LiveMapPayloadBuilder
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TruckFeaturesTest {

    @Test
    fun destinationPointProjectsAccuratelyEastAndNorth() {
        val startLat = 41.5868
        val startLon = -93.6250
        val projected = GeoUtils.destinationPoint(startLat, startLon, bearingDeg = 90.0, distanceMiles = 200.0)
        val dist = GeoUtils.milesBetween(startLat, startLon, projected.lat, projected.lon)
        assertEquals(200.0, dist, 1.5)
        assertTrue(projected.lon > startLon)
    }

    @Test
    fun wmoLabelsAndStateFuelPricesWork() {
        assertEquals("Snow", UsRoadKnowledge.wmoConditionLabel(73))
        assertEquals("Thunderstorm", UsRoadKnowledge.wmoConditionLabel(95))
        val (regIa, dslIa, noteIa) = UsRoadKnowledge.estimateStationPrices("IA", "Love's")
        val (regCa, _, _) = UsRoadKnowledge.estimateStationPrices("CA", "Chevron")
        assertTrue(regCa > regIa)
        assertTrue(dslIa > regIa)
        assertTrue(noteIa.contains("IA"))
    }

    @Test
    fun driveSmarterBandClassificationIdentifiesBands() {
        assertEquals("Ka Band", DriveSmarterBridgeService.classifyBandOrType("Ka 34.7 GHz detected ahead"))
        assertEquals("Laser Alert", DriveSmarterBridgeService.classifyBandOrType("Laser Lidar alert"))
        assertEquals("Police Spotted", DriveSmarterBridgeService.classifyBandOrType("Police reported ahead"))
    }

    @Test
    fun freeDriveMapPayloadSerializesIncomingWeatherStopsFuelAndRadarAlerts() {
        val tel = TelemetrySnapshot(lat = 41.5868, lon = -93.6250, speedMph = 68.0, bearingDeg = 90.0, cardinalHeading = "E")
        val incoming = IncomingWeatherReport(
            current = CurrentTruckWeather(36.0, "Mostly Clear", 1, 12.0, 20.0),
            aheadPoints = listOf(
                IncomingWeatherPoint("75 mi E", "E", 75, 41.6, -92.2, 66, 31.0, "Snow", 38.0, 0.2, 55, listOf("Snow"))
            ),
            headline = "Snow approaching 75 mi ahead",
        )
        val stop = RestStop("s1", "Iowa 80 TA", StopType.TRUCK_STOP, "TA", 41.61, -90.6, "IA", 155.0, 155.0, true, true, true, OvernightRule("IA", OvernightStatus.ALLOWED, 24, "24h"))
        val fuel = FuelStation("f1", "Love's #312", "Love's", 41.59, -93.5, "IA", 5.2, true, true, 2.90, 3.52, "Est. IA avg")
        val radar = RadarDetectorAlert("r1", "Drive Smarter", "Ka Band", "Ka 34.7 GHz ahead", 41.60, -93.1, 1_765_500_000L)

        val payload = LiveMapPayloadBuilder.buildFreeDrivePayloadJson(tel, incoming, listOf(stop), listOf(fuel), listOf(radar))
        assertTrue(payload["isFreeDrive"]!!.jsonPrimitive.boolean)
        assertEquals(2, payload["polyline"]!!.jsonArray.size)
        assertEquals(1, payload["checkpoints"]!!.jsonArray.size)
        assertEquals(1, payload["stops"]!!.jsonArray.size)
        assertEquals(1, payload["fuelStations"]!!.jsonArray.size)
        assertEquals(1, payload["radarAlerts"]!!.jsonArray.size)
        assertEquals("Ka Band", payload["radarAlerts"]!!.jsonArray[0].jsonObject["band"]!!.jsonPrimitive.content)
    }
}
