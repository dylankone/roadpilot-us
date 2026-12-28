package com.roadpilot.us.data.local

import android.content.Context
import com.roadpilot.us.BuildConfig
import com.roadpilot.us.data.network.HttpClientProvider
import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.CityTimingRule
import com.roadpilot.us.domain.model.NwsAlert
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.domain.model.TripConfig
import com.roadpilot.us.domain.model.TripRoute
import com.roadpilot.us.domain.model.WaypointWeather
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.time.LocalDate

@Serializable
data class CachedTripBundle(
    val config: TripConfig = TripConfig(),
    val route: TripRoute? = null,
    val weatherBySample: Map<Int, WaypointWeather> = emptyMap(),
    val alerts: List<NwsAlert> = emptyList(),
    val restStops: List<RestStop> = emptyList(),
    val cityRules: List<CityTimingRule> = UsRoadKnowledge.defaultCityTimingRules(),
    val cachedAtEpochMs: Long = 0L,
)

class LocalStorage(context: Context) {

    private val prefs = context.getSharedPreferences("roadpilot_prefs", Context.MODE_PRIVATE)
    private val cacheFile = File(context.filesDir, "trip_cache_v1.json")
    private val json = HttpClientProvider.json

    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    var geminiModel: String
        get() = prefs.getString("gemini_model", "gemini-4-hydrogen") ?: "gemini-4-hydrogen"
        set(value) = prefs.edit().putString("gemini_model", value).apply()

    var autoSpeakGuidance: Boolean
        get() = prefs.getBoolean("auto_speak", true)
        set(value) = prefs.edit().putBoolean("auto_speak", value).apply()

    var autoMuteRestrictedScanner: Boolean
        get() = prefs.getBoolean("auto_mute_scanner", true)
        set(value) = prefs.edit().putBoolean("auto_mute_scanner", value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean("keep_screen_on", true)
        set(value) = prefs.edit().putBoolean("keep_screen_on", value).apply()

    var proactiveSpokenAlerts: Boolean
        get() = prefs.getBoolean("proactive_spoken_alerts", true)
        set(value) = prefs.edit().putBoolean("proactive_spoken_alerts", value).apply()

    var freeDriveMode: Boolean
        get() = prefs.getBoolean("free_drive_mode", true)
        set(value) = prefs.edit().putBoolean("free_drive_mode", value).apply()

    var avoidCamerasMode: Boolean
        get() = prefs.getBoolean("avoid_cameras_mode", false)
        set(value) = prefs.edit().putBoolean("avoid_cameras_mode", value).apply()

    var continuousAutoSync: Boolean
        get() = prefs.getBoolean("continuous_auto_sync", BuildConfig.ENABLE_SCANNER_AND_COBRA)
        set(value) = prefs.edit().putBoolean("continuous_auto_sync", value).apply()

    var tomTomApiKey: String
        get() = prefs.getString("tomtom_api_key", "") ?: ""
        set(value) = prefs.edit().putString("tomtom_api_key", value.trim()).apply()

    var autoFuelPercent: Double
        get() = prefs.getFloat("auto_fuel_pct", 78f).toDouble()
        set(value) = prefs.edit().putFloat("auto_fuel_pct", value.toFloat()).apply()

    var todayDriveSeconds: Long
        get() {
            val todayKey = LocalDate.now().toString()
            val savedKey = prefs.getString("today_drive_date", "")
            return if (savedKey == todayKey) prefs.getLong("today_drive_sec", 0L) else 0L
        }
        set(value) {
            val todayKey = LocalDate.now().toString()
            prefs.edit()
                .putString("today_drive_date", todayKey)
                .putLong("today_drive_sec", value)
                .apply()
        }

    fun saveBundle(bundle: CachedTripBundle) {
        runCatching {
            cacheFile.writeText(json.encodeToString(bundle))
        }
    }

    fun loadBundle(): CachedTripBundle {
        if (!cacheFile.exists()) return CachedTripBundle()
        return runCatching {
            val loaded = json.decodeFromString<CachedTripBundle>(cacheFile.readText())
            if (loaded.cityRules.isEmpty()) {
                loaded.copy(cityRules = UsRoadKnowledge.defaultCityTimingRules())
            } else {
                loaded
            }
        }.getOrElse { CachedTripBundle() }
    }
}
