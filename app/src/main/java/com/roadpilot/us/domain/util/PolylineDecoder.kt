package com.roadpilot.us.domain.util

import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.RoutePoint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object GeoUtils {
    private const val EARTH_RADIUS_MILES = 3958.7613

    fun milesBetween(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val lat1 = Math.toRadians(aLat)
        val lat2 = Math.toRadians(bLat)
        val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
        return EARTH_RADIUS_MILES * c
    }

    fun milesBetween(a: LatLon, b: LatLon): Double = milesBetween(a.lat, a.lon, b.lat, b.lon)

    fun bearingDegrees(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val lat1 = Math.toRadians(aLat)
        val lat2 = Math.toRadians(bLat)
        val dLon = Math.toRadians(bLon - aLon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val deg = Math.toDegrees(atan2(y, x))
        return (deg + 360.0) % 360.0
    }

    fun cardinalHeading(bearingDeg: Double): String {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((bearingDeg % 360.0) + 360.0) % 360.0 / 45.0 + 0.5).toInt() % 8
        return dirs[idx]
    }

    /**
     * Decodes an encoded polyline string (precision 1e6 for OSRM polyline6, or 1e5 for polyline5).
     */
    fun decodePolyline(encoded: String, precision: Int = 6): List<LatLon> {
        if (encoded.isBlank()) return emptyList()
        val factor = 10.0.pow(precision)
        val path = mutableListOf<LatLon>()
        var index = 0
        var lat = 0
        var lon = 0

        while (index < encoded.length) {
            var result = 0
            var shift = 0
            var b: Int
            do {
                if (index >= encoded.length) break
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dLat

            result = 0
            shift = 0
            do {
                if (index >= encoded.length) break
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dLon = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lon += dLon

            path.add(LatLon(lat / factor, lon / factor))
        }
        return path
    }

    /**
     * Samples a decoded polyline into evenly spaced RoutePoints along the route.
     */
    fun samplePolyline(
        points: List<LatLon>,
        totalDurationMinutes: Double,
        stepMiles: Double = 40.0,
        maxSamples: Int = 45,
    ): List<RoutePoint> {
        if (points.isEmpty()) return emptyList()
        if (points.size == 1) {
            return listOf(
                RoutePoint(
                    index = 0,
                    lat = points[0].lat,
                    lon = points[0].lon,
                    cumulativeMiles = 0.0,
                    baselineDurationMinutes = 0.0,
                    timeZoneId = estimateUsTimeZone(points[0].lat, points[0].lon),
                )
            )
        }

        val cumMiles = DoubleArray(points.size)
        var totalMiles = 0.0
        for (i in 1 until points.size) {
            totalMiles += milesBetween(points[i - 1], points[i])
            cumMiles[i] = totalMiles
        }

        val effectiveStep = if (totalMiles / stepMiles > maxSamples - 1) {
            totalMiles / (maxSamples - 1)
        } else {
            stepMiles
        }.coerceAtLeast(5.0)

        val sampled = mutableListOf<RoutePoint>()
        var nextTargetMile = 0.0
        var idx = 0
        for (i in points.indices) {
            val m = cumMiles[i]
            val isLast = i == points.lastIndex
            if (i == 0 || m >= nextTargetMile || isLast) {
                if (isLast && sampled.isNotEmpty() && (m - sampled.last().cumulativeMiles) < 3.0) {
                    // Replace last if very close to end so exact destination is preserved
                    sampled[sampled.lastIndex] = RoutePoint(
                        index = sampled.lastIndex,
                        lat = points[i].lat,
                        lon = points[i].lon,
                        cumulativeMiles = m,
                        baselineDurationMinutes = totalDurationMinutes,
                        timeZoneId = estimateUsTimeZone(points[i].lat, points[i].lon),
                    )
                } else {
                    val frac = if (totalMiles > 0.0) m / totalMiles else 0.0
                    sampled.add(
                        RoutePoint(
                            index = idx++,
                            lat = points[i].lat,
                            lon = points[i].lon,
                            cumulativeMiles = m,
                            baselineDurationMinutes = totalDurationMinutes * frac,
                            timeZoneId = estimateUsTimeZone(points[i].lat, points[i].lon),
                        )
                    )
                    nextTargetMile = m + effectiveStep
                }
            }
        }
        return sampled
    }

    fun nearestRouteMile(lat: Double, lon: Double, samplePoints: List<RoutePoint>): Double {
        if (samplePoints.isEmpty()) return 0.0
        var best = samplePoints[0]
        var bestDist = Double.MAX_VALUE
        for (p in samplePoints) {
            val d = milesBetween(lat, lon, p.lat, p.lon)
            if (d < bestDist) {
                bestDist = d
                best = p
            }
        }
        return best.cumulativeMiles
    }

    fun estimateUsTimeZone(lat: Double, lon: Double): String {
        // Approximate US continental timezones before Open-Meteo returns exact tz
        return when {
            lon < -114.8 -> "America/Los_Angeles"
            lon < -109.0 && lat < 37.0 -> "America/Phoenix"
            lon < -102.0 -> "America/Denver"
            lon < -86.5 -> "America/Chicago"
            else -> "America/New_York"
        }
    }

    /**
     * Projects a destination point along a forward compass bearing for a given distance in miles.
     */
    fun destinationPoint(lat: Double, lon: Double, bearingDeg: Double, distanceMiles: Double): LatLon {
        val angularDist = distanceMiles / EARTH_RADIUS_MILES
        val brng = Math.toRadians(bearingDeg)
        val lat1 = Math.toRadians(lat)
        val lon1 = Math.toRadians(lon)

        val lat2 = Math.asin(
            sin(lat1) * cos(angularDist) + cos(lat1) * sin(angularDist) * cos(brng)
        )
        val lon2 = lon1 + atan2(
            sin(brng) * sin(angularDist) * cos(lat1),
            cos(angularDist) - sin(lat1) * sin(lat2)
        )
        val normLon = ((Math.toDegrees(lon2) + 540.0) % 360.0) - 180.0
        return LatLon(Math.toDegrees(lat2), normLon)
    }
}
