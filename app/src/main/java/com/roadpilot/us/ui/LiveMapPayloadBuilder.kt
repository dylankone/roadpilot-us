package com.roadpilot.us.ui

import com.roadpilot.us.domain.model.FuelStation
import com.roadpilot.us.domain.model.IncomingWeatherReport
import com.roadpilot.us.domain.model.LatLon
import com.roadpilot.us.domain.model.OptimizationScenario
import com.roadpilot.us.domain.model.RadarDetectorAlert
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.RoadIncident
import com.roadpilot.us.domain.model.SurveillanceCamera
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.model.TimelinePointEvaluation
import com.roadpilot.us.domain.model.TripIntelligence
import com.roadpilot.us.domain.util.GeoUtils
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

object LiveMapPayloadBuilder {

    fun downsamplePolyline(points: List<LatLon>, maxPoints: Int = 320): List<LatLon> {
        if (points.size <= maxPoints || maxPoints < 2) return points
        val step = (points.size - 1).toDouble() / (maxPoints - 1)
        val out = mutableListOf<LatLon>()
        for (i in 0 until maxPoints - 1) {
            out.add(points[(i * step).toInt()])
        }
        out.add(points.last())
        return out
    }

    fun buildPayloadJson(
        intel: TripIntelligence,
        scenarioTimeline: List<TimelinePointEvaluation>,
        selectedScenario: OptimizationScenario,
        radarAlerts: List<RadarDetectorAlert> = emptyList(),
        fuelStations: List<FuelStation> = emptyList(),
        cameras: List<SurveillanceCamera> = emptyList(),
        incidents: List<RoadIncident> = emptyList(),
    ): JsonObject {
        val poly = downsamplePolyline(intel.route.polylinePoints, maxPoints = 320)
        val recommendedStopId = selectedScenario.stopTarget?.id

        return buildJsonObject {
            put("routeKey", "${intel.route.originLabel}|${intel.route.destinationLabel}|${intel.route.totalMiles.roundToInt()}")
            put("isFreeDrive", false)
            put("gps", gpsJson(intel.telemetry))
            put("polyline", buildJsonArray {
                poly.forEach { pt ->
                    add(JsonArray(listOf(JsonPrimitive(pt.lat), JsonPrimitive(pt.lon))))
                }
            })
            put("checkpoints", buildJsonArray {
                scenarioTimeline.forEach { item ->
                    add(buildJsonObject {
                        put("lat", item.samplePoint.lat)
                        put("lon", item.samplePoint.lon)
                        put("mile", item.samplePoint.cumulativeMiles.roundToInt())
                        put("eta", "${item.localTimeFormatted} ${item.timeZoneAbbr}")
                        put("severity", item.stormSeverityScore)
                        put("tempF", item.weatherSlot?.tempF?.roundToInt()?.toString() ?: "?")
                        put("gustMph", item.weatherSlot?.windGustMph?.roundToInt()?.toString() ?: "?")
                        put("metro", item.metroStatus.orEmpty())
                        put("tags", item.hazardTags.joinToString(", "))
                    })
                }
            })
            put("stops", stopsJson(intel.upcomingStops.take(60), recommendedStopId))
            put("alerts", buildJsonArray {
                intel.activeAlerts.take(8).forEach { a ->
                    add(buildJsonObject {
                        put("event", a.event)
                        put("headline", a.headline)
                        put("lat", a.lat)
                        put("lon", a.lon)
                    })
                }
            })
            put("radarAlerts", radarAlertsJson(radarAlerts))
            put("fuelStations", fuelStationsJson(fuelStations))
            put("cameras", camerasJson(cameras))
            put("incidents", incidentsJson(incidents))
        }
    }

    fun buildFreeDrivePayloadJson(
        telemetry: TelemetrySnapshot,
        incoming: IncomingWeatherReport?,
        stops: List<RestStop>,
        fuelStations: List<FuelStation>,
        radarAlerts: List<RadarDetectorAlert>,
        cameras: List<SurveillanceCamera> = emptyList(),
        incidents: List<RoadIncident> = emptyList(),
    ): JsonObject {
        val forwardCone = if (telemetry.speedMph >= 5.0) {
            listOf(
                LatLon(telemetry.lat, telemetry.lon),
                GeoUtils.destinationPoint(telemetry.lat, telemetry.lon, telemetry.bearingDeg, 130.0),
            )
        } else {
            emptyList()
        }

        return buildJsonObject {
            put("routeKey", "free_drive_${(telemetry.lat * 10).roundToInt()}_${(telemetry.lon * 10).roundToInt()}")
            put("isFreeDrive", true)
            put("gps", gpsJson(telemetry))
            put("polyline", buildJsonArray {
                forwardCone.forEach { pt ->
                    add(JsonArray(listOf(JsonPrimitive(pt.lat), JsonPrimitive(pt.lon))))
                }
            })
            put("checkpoints", buildJsonArray {
                incoming?.aheadPoints?.forEach { pt ->
                    add(buildJsonObject {
                        put("lat", pt.lat)
                        put("lon", pt.lon)
                        put("mile", pt.distanceMiles)
                        put("eta", "${pt.label} (~${pt.etaMinutes}m)")
                        put("severity", pt.stormSeverityScore)
                        put("tempF", pt.tempF.roundToInt().toString())
                        put("gustMph", pt.windGustMph.roundToInt().toString())
                        put("metro", pt.conditionLabel)
                        put("tags", pt.hazardTags.joinToString(", "))
                    })
                }
            })
            put("stops", stopsJson(stops.take(60), recommendedStopId = null))
            put("alerts", buildJsonArray {
                incoming?.alerts?.take(8)?.forEach { a ->
                    add(buildJsonObject {
                        put("event", a.event)
                        put("headline", a.headline)
                        put("lat", a.lat)
                        put("lon", a.lon)
                    })
                }
            })
            put("radarAlerts", radarAlertsJson(radarAlerts))
            put("fuelStations", fuelStationsJson(fuelStations))
            put("cameras", camerasJson(cameras))
            put("incidents", incidentsJson(incidents))
        }
    }

    private fun gpsJson(t: TelemetrySnapshot) = buildJsonObject {
        put("lat", t.lat)
        put("lon", t.lon)
        put("speedMph", t.speedMph.roundToInt())
        put("heading", t.cardinalHeading)
    }

    private fun stopsJson(stops: List<RestStop>, recommendedStopId: String?) = buildJsonArray {
        stops.forEach { stop ->
            add(buildJsonObject {
                put("id", stop.id)
                put("name", stop.name)
                put("lat", stop.lat)
                put("lon", stop.lon)
                put("aheadMiles", stop.distanceAheadMiles.roundToInt())
                put("ruleSummary", stop.overnightRule.summary)
                put("recommended", stop.id == recommendedStopId)
            })
        }
    }

    private fun radarAlertsJson(alerts: List<RadarDetectorAlert>) = buildJsonArray {
        alerts.take(20).forEach { r ->
            add(buildJsonObject {
                put("source", r.source)
                put("band", r.bandOrType)
                put("message", r.message)
                put("lat", r.lat)
                put("lon", r.lon)
            })
        }
    }

    private fun fuelStationsJson(stations: List<FuelStation>) = buildJsonArray {
        stations.take(12).forEach { f ->
            add(buildJsonObject {
                put("name", f.name)
                put("lat", f.lat)
                put("lon", f.lon)
                put("distMi", ((f.distanceMiles * 10.0).roundToInt() / 10.0))
                put("reg", f.estRegularPrice)
                put("diesel", f.estDieselPrice)
                put("note", f.priceNote)
            })
        }
    }

    private fun camerasJson(cameras: List<SurveillanceCamera>) = buildJsonArray {
        cameras.take(60).forEach { c ->
            add(buildJsonObject {
                put("type", c.type)
                put("operator", c.operatorName)
                put("lat", c.lat)
                put("lon", c.lon)
                put("distMi", ((c.distanceMiles * 10.0).roundToInt() / 10.0))
            })
        }
    }

    private fun incidentsJson(incidents: List<RoadIncident>) = buildJsonArray {
        incidents.take(35).forEach { inc ->
            add(buildJsonObject {
                put("type", inc.type)
                put("road", inc.roadName)
                put("desc", inc.description)
                put("closed", inc.isFullClosure)
                put("lat", inc.lat)
                put("lon", inc.lon)
                put("distMi", ((inc.distanceMiles * 10.0).roundToInt() / 10.0))
            })
        }
    }
}
