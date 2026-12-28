package com.roadpilot.us.domain.util

object AutoSyncPolicy {
    const val NEARBY_MIN_DISTANCE_MILES = 2.0
    const val NEARBY_INTERVAL_MS = 3L * 60L * 1000L
    const val NEARBY_MIN_COOLDOWN_MS = 35_000L

    const val CORRIDOR_MIN_DISTANCE_MILES = 5.0
    const val CORRIDOR_INTERVAL_MS = 5L * 60L * 1000L
    const val CORRIDOR_MIN_COOLDOWN_MS = 45_000L

    fun shouldRunNearbySync(
        enabled: Boolean,
        isCurrentlyLoading: Boolean,
        movedMiles: Double,
        elapsedMs: Long,
    ): Boolean {
        if (!enabled || isCurrentlyLoading) return false
        if (elapsedMs < NEARBY_MIN_COOLDOWN_MS) return false
        return movedMiles >= NEARBY_MIN_DISTANCE_MILES || elapsedMs >= NEARBY_INTERVAL_MS
    }

    fun shouldRunCorridorSync(
        enabled: Boolean,
        isCurrentlyRefreshing: Boolean,
        movedMiles: Double,
        elapsedMs: Long,
    ): Boolean {
        if (!enabled || isCurrentlyRefreshing) return false
        if (elapsedMs < CORRIDOR_MIN_COOLDOWN_MS) return false
        return movedMiles >= CORRIDOR_MIN_DISTANCE_MILES || elapsedMs >= CORRIDOR_INTERVAL_MS
    }

    fun formatSyncAge(lastSyncedEpochMs: Long, nowEpochMs: Long = System.currentTimeMillis()): String {
        if (lastSyncedEpochMs <= 0L) return "Syncing..."
        val deltaSec = ((nowEpochMs - lastSyncedEpochMs) / 1000L).coerceAtLeast(0L)
        return when {
            deltaSec < 45L -> "just now"
            deltaSec < 3600L -> "${deltaSec / 60L}m ago"
            else -> "${deltaSec / 3600L}h ago"
        }
    }
}
