package com.roadpilot.us.domain.alerts

import com.roadpilot.us.domain.model.RoadIncident
import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.SurveillanceCamera
import com.roadpilot.us.domain.model.TripIntelligence
import kotlin.math.roundToInt

/**
 * Evaluates TripIntelligence updates and emits deduplicated spoken announcements
 * for NWS alerts, storm/sleep strategy shifts, approaching stops, and state/fuel warnings.
 */
class ProactiveAlertEngine {

    private val announcedAlertIds = mutableSetOf<String>()
    private var lastRecommendationKey: String? = null
    private var lastRecommendationAtMs: Long = 0L
    private val approachedStopIds = mutableSetOf<String>()
    private val announcedScannerWarnings = mutableSetOf<String>()
    private val announcedAdvisoryWarnings = mutableSetOf<String>()
    private val announcedClosureIds = mutableSetOf<String>()
    private val announcedCameraIds = mutableSetOf<String>()

    fun reset() {
        announcedAlertIds.clear()
        lastRecommendationKey = null
        lastRecommendationAtMs = 0L
        approachedStopIds.clear()
        announcedScannerWarnings.clear()
        announcedAdvisoryWarnings.clear()
        announcedClosureIds.clear()
        announcedCameraIds.clear()
    }

    fun evaluate(intel: TripIntelligence, nowMs: Long, includeScannerLawAlerts: Boolean = true): List<String> {
        val spoken = mutableListOf<String>()

        // 1. New NWS active alerts
        val newAlerts = intel.activeAlerts.filter { announcedAlertIds.add(it.id) }
        if (newAlerts.isNotEmpty()) {
            val combined = newAlerts.take(2).joinToString(" ") { alert ->
                "Weather alert ahead: ${alert.event}. ${alert.headline}"
            }
            spoken.add(combined)
        }

        // 2. Tactical recommendation change (pull over, sleep, or significant storm >= 45)
        val top = intel.topRecommendation
        val recKey = "${top.type.name}:${top.stopTarget?.id ?: "none"}:${top.waitMinutes}"
        val isActionable = top.type == ScenarioType.PULL_OVER_WAIT ||
            top.type == ScenarioType.SLEEP_AT_STOP ||
            top.peakStormScore >= 45
        val cooldownElapsed = (nowMs - lastRecommendationAtMs) >= 20L * 60L * 1000L

        if (isActionable && (recKey != lastRecommendationKey || cooldownElapsed)) {
            lastRecommendationKey = recKey
            lastRecommendationAtMs = nowMs
            spoken.add("${top.headline} ${top.rationale}".trim())
        } else if (lastRecommendationKey == null) {
            lastRecommendationKey = recKey
            lastRecommendationAtMs = nowMs
        }

        // 3. Approaching recommended stop within 20 miles
        val targetStop = top.stopTarget
        if (targetStop != null && targetStop.distanceAheadMiles in 1.0..20.0) {
            if (approachedStopIds.add(targetStop.id)) {
                spoken.add(
                    "Approaching recommended stop, ${targetStop.name}, in ${targetStop.distanceAheadMiles.roundToInt()} miles."
                )
            }
        }

        // 4. Restricted mobile scanner state warning
        if (includeScannerLawAlerts) {
            val scannerWarn = intel.scannerLawWarning
            if (!scannerWarn.isNullOrBlank() && announcedScannerWarnings.add(scannerWarn)) {
                spoken.add(scannerWarn)
            }
        }

        // 5. Fuel & mountain pass advisories
        val newAdvisories = (intel.fuelWarnings + intel.mountainPassWarnings)
            .filter { announcedAdvisoryWarnings.add(it) }
        if (newAdvisories.isNotEmpty()) {
            spoken.add(newAdvisories.first())
        }

        return spoken
    }

    fun evaluateClosuresAndCameras(
        incidents: List<RoadIncident>,
        cameras: List<SurveillanceCamera>,
        avoidCamerasMode: Boolean,
    ): List<String> {
        val out = mutableListOf<String>()
        val urgentClosures = incidents
            .filter { it.isFullClosure && it.distanceMiles <= 45.0 }
            .filter { announcedClosureIds.add(it.id) }
        if (urgentClosures.isNotEmpty()) {
            val first = urgentClosures.first()
            out.add(
                "Road closure reported on ${first.roadName}, ${first.distanceMiles.roundToInt()} miles ahead: ${first.description}"
            )
        }

        if (avoidCamerasMode) {
            val closeCams = cameras
                .filter { it.distanceMiles <= 1.5 }
                .filter { announcedCameraIds.add(it.id) }
            if (closeCams.isNotEmpty()) {
                val c = closeCams.first()
                out.add("${c.type} within ${"%.1f".format(c.distanceMiles)} miles.")
            }
        }
        return out
    }
}
