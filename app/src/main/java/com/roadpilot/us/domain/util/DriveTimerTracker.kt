package com.roadpilot.us.domain.util

import com.roadpilot.us.domain.model.DriveTimerState

class DriveTimerTracker(
    initialTodaySeconds: Long = 0L,
) {
    private var continuousSeconds: Long = 0L
    private var todayTotalSeconds: Long = initialTodaySeconds.coerceAtLeast(0L)
    private var currentBreakSeconds: Long = 0L

    fun onTick(speedMph: Double, elapsedSeconds: Long = 1L): DriveTimerState {
        val sec = elapsedSeconds.coerceAtLeast(0L)
        val rolling = speedMph >= 10.0
        if (rolling) {
            continuousSeconds += sec
            todayTotalSeconds += sec
            currentBreakSeconds = 0L
        } else {
            currentBreakSeconds += sec
            // 15 minutes parked resets the continuous rolling stretch timer
            if (currentBreakSeconds >= 900L) {
                continuousSeconds = 0L
            }
        }
        return currentState(rolling)
    }

    fun resetContinuousAndBreak(): DriveTimerState {
        continuousSeconds = 0L
        currentBreakSeconds = 0L
        return currentState(false)
    }

    fun resetToday(): DriveTimerState {
        continuousSeconds = 0L
        todayTotalSeconds = 0L
        currentBreakSeconds = 0L
        return currentState(false)
    }

    fun currentState(isRolling: Boolean = false): DriveTimerState = DriveTimerState(
        continuousDriveSeconds = continuousSeconds,
        todayTotalDriveSeconds = todayTotalSeconds,
        currentBreakSeconds = currentBreakSeconds,
        isRolling = isRolling,
        breakRecommended = continuousSeconds >= 9000L, // 2.5 hours continuous driving
    )

    companion object {
        fun formatDuration(seconds: Long): String {
            val h = seconds / 3600L
            val m = (seconds % 3600L) / 60L
            return "${h}h ${m}m"
        }
    }
}
