package com.roadpilot.us.domain.util

import com.roadpilot.us.domain.model.CrosswindInfo
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object CrosswindCalculator {

    fun calculate(
        windSpeedMph: Double,
        windGustMph: Double,
        windFromDeg: Double,
        truckHeadingDeg: Double,
    ): CrosswindInfo {
        val effectiveWind = maxOf(windSpeedMph, windGustMph)
        val deltaDeg = (((windFromDeg - truckHeadingDeg) + 540.0) % 360.0) - 180.0
        val rad = Math.toRadians(deltaDeg)

        val rawCross = effectiveWind * sin(rad)
        val crosswindMph = abs(rawCross)
        val headwindMph = effectiveWind * cos(rad)

        val sideLabel = when {
            crosswindMph < 8.0 -> if (headwindMph >= 0.0) "Head" else "Tail"
            rawCross > 0.0 -> "Right"
            else -> "Left"
        }

        val severity = when {
            crosswindMph >= 45.0 -> "SEVERE"
            crosswindMph >= 30.0 -> "HIGH"
            crosswindMph >= 18.0 -> "MODERATE"
            else -> "LOW"
        }

        val crossRounded = crosswindMph.roundToInt()
        val headRounded = abs(headwindMph).roundToInt()
        val summary = when (sideLabel) {
            "Left" -> "$crossRounded mph Crosswind (L→R)"
            "Right" -> "$crossRounded mph Crosswind (R→L)"
            "Head" -> "$headRounded mph Headwind"
            else -> "$headRounded mph Tailwind"
        }

        return CrosswindInfo(
            crosswindMph = crosswindMph,
            headwindMph = headwindMph,
            sideLabel = sideLabel,
            severity = severity,
            summary = summary,
        )
    }
}
