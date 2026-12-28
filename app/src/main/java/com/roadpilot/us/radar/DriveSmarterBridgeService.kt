package com.roadpilot.us.radar

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.roadpilot.us.domain.model.RadarDetectorAlert
import com.roadpilot.us.location.TripTrackingService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * NotificationListener bridge that captures live alerts from Drive Smarter / Cobra / Escort apps
 * while Drive Smarter remains connected to the Cobra RAD 480i over Bluetooth, stamping each
 * alert with the truck's GPS so RoadPilot can plot & speak it live.
 */
class DriveSmarterBridgeService : NotificationListenerService() {

    companion object {
        private val _alertsFlow = MutableStateFlow<List<RadarDetectorAlert>>(emptyList())
        val alertsFlow: StateFlow<List<RadarDetectorAlert>> = _alertsFlow.asStateFlow()

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            val cn = ComponentName(context, DriveSmarterBridgeService::class.java)
            return flat.contains(cn.flattenToString()) || flat.contains(cn.flattenToShortString())
        }

        fun openNotificationAccessSettings(context: Context) {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }

        fun pushAlert(
            source: String,
            bandOrType: String,
            message: String,
            lat: Double,
            lon: Double,
        ) {
            val now = System.currentTimeMillis()
            val alert = RadarDetectorAlert(
                id = UUID.randomUUID().toString().take(8),
                source = source,
                bandOrType = bandOrType,
                message = message,
                lat = lat,
                lon = lon,
                timestampEpochMs = now,
            )
            // Keep latest 30 alerts from the past 90 minutes
            val cutoff = now - 90L * 60L * 1000L
            val updated = (listOf(alert) + _alertsFlow.value)
                .filter { it.timestampEpochMs >= cutoff }
                .take(30)
            _alertsFlow.value = updated
        }

        fun clearAlerts() {
            _alertsFlow.value = emptyList()
        }

        fun classifyBandOrType(text: String): String {
            val lower = text.lowercase()
            return when {
                lower.contains("laser") -> "Laser Alert"
                lower.contains("ka") -> "Ka Band"
                lower.contains("k band") || lower.contains("k-band") -> "K Band"
                lower.contains("x band") || lower.contains("x-band") -> "X Band"
                lower.contains("police") || lower.contains("patrol") -> "Police Spotted"
                lower.contains("camera") || lower.contains("red light") -> "Speed / Red Light Cam"
                lower.contains("speed trap") -> "Speed Trap"
                lower.contains("hazard") || lower.contains("accident") -> "Road Hazard"
                else -> "Radar / Community Alert"
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName?.lowercase().orEmpty()
        if (!pkg.contains("drivesmarter") && !pkg.contains("cobra") && !pkg.contains("escort") && !pkg.contains("iradar")) {
            return
        }
        val extras = sbn?.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val combined = listOf(title, text).filter { it.isNotBlank() }.joinToString(" — ")
        if (combined.isBlank()) return

        // Ignore persistent background service "connected / running" status notifications
        val lower = combined.lowercase()
        if (lower.contains("running in background") ||
            lower.contains("connected to") ||
            lower.contains("searching for device") ||
            lower.contains("service active")
        ) {
            return
        }

        val gps = TripTrackingService.telemetryFlow.value
        val band = classifyBandOrType(combined)
        pushAlert(
            source = "Drive Smarter",
            bandOrType = band,
            message = combined,
            lat = gps.lat,
            lon = gps.lon,
        )
    }
}
