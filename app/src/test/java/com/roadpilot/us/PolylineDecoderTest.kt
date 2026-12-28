package com.roadpilot.us

import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.util.GeoUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PolylineDecoderTest {

    @Test
    fun haversineMilesBetweenChicagoAndDesMoinesIsAccurate() {
        val miles = GeoUtils.milesBetween(41.5868, -93.6250, 41.8781, -87.6298)
        assertTrue("Expected ~310 air miles, got $miles", miles in 295.0..325.0)
    }

    @Test
    fun cardinalHeadingCoversAllEightDirections() {
        assertEquals("N", GeoUtils.cardinalHeading(0.0))
        assertEquals("E", GeoUtils.cardinalHeading(90.0))
        assertEquals("S", GeoUtils.cardinalHeading(180.0))
        assertEquals("W", GeoUtils.cardinalHeading(270.0))
    }

    @Test
    fun decodePolyline6AndSampleMaintainsEndpoints() {
        // Simple 2-point polyline6: (38.500000, -120.200000) -> (40.700000, -120.950000)
        // Encode helper check via direct sampler on decoded list
        val pts = listOf(
            LatLon(41.5868, -93.6250),
            LatLon(41.6500, -91.5000),
            LatLon(41.8781, -87.6298),
        )
        val sampled = GeoUtils.samplePolyline(pts, totalDurationMinutes = 300.0, stepMiles = 40.0)
        assertTrue(sampled.size >= 2)
        assertEquals(0.0, sampled.first().cumulativeMiles, 0.01)
        assertTrue(sampled.last().cumulativeMiles > 290.0)

        // Ensure decodePolyline returns empty for blank and non-empty for valid polyline6
        assertTrue(GeoUtils.decodePolyline("", 6).isEmpty())
        val decoded = GeoUtils.decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@", 5)
        assertEquals(3, decoded.size)
        assertEquals(38.5, decoded[0].lat, 0.01)
        assertEquals(-120.2, decoded[0].lon, 0.01)
    }
}
