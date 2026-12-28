package com.roadpilot.us.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.roadpilot.us.MainActivity
import com.roadpilot.us.data.local.LocalStorage
import com.roadpilot.us.domain.model.TelemetrySnapshot
import com.roadpilot.us.domain.util.GeoUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

class TripTrackingService : Service() {

    companion object {
        private const val CHANNEL_ID = "roadpilot_tracking"
        private const val NOTIF_ID = 4012
        const val ACTION_STOP_TRACKING = "com.roadpilot.us.ACTION_STOP_TRACKING"

        private val _telemetry = MutableStateFlow(TelemetrySnapshot(timestampEpochMs = System.currentTimeMillis()))
        val telemetryFlow: StateFlow<TelemetrySnapshot> = _telemetry.asStateFlow()

        private val _isRunning = MutableStateFlow(false)
        val isRunningFlow: StateFlow<Boolean> = _isRunning.asStateFlow()

        @Volatile
        var onStoppedFromNotification: (() -> Unit)? = null

        private var latestNotificationHeadline = "Monitoring route, weather & timing..."

        fun publishSimulatedTelemetry(snapshot: TelemetrySnapshot, headline: String? = null) {
            _telemetry.value = snapshot
            if (!headline.isNullOrBlank()) {
                latestNotificationHeadline = headline
            }
        }

        fun updateHeadline(headline: String) {
            latestNotificationHeadline = headline
        }

        fun start(context: Context) {
            val intent = Intent(context, TripTrackingService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TripTrackingService::class.java))
        }

        @SuppressLint("MissingPermission")
        fun fetchOneShotLocation(context: Context, onResult: (TelemetrySnapshot) -> Unit) {
            val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (!fine && !coarse) return

            runCatching {
                LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                    .addOnSuccessListener { loc ->
                        if (loc == null || _telemetry.value.isSimulated) return@addOnSuccessListener
                        val speedMph = if (loc.hasSpeed()) loc.speed * 2.236936 else 0.0
                        val bearing = if (loc.hasBearing()) loc.bearing.toDouble() else _telemetry.value.bearingDeg
                        val altFt = if (loc.hasAltitude()) loc.altitude * 3.28084 else _telemetry.value.altitudeFt
                        val snap = TelemetrySnapshot(
                            lat = loc.latitude,
                            lon = loc.longitude,
                            speedMph = speedMph,
                            bearingDeg = bearing,
                            cardinalHeading = GeoUtils.cardinalHeading(bearing),
                            altitudeFt = altFt,
                            gradePercent = _telemetry.value.gradePercent,
                            currentRoadName = _telemetry.value.currentRoadName,
                            accuracyMeters = loc.accuracy,
                            timestampEpochMs = System.currentTimeMillis(),
                            isSimulated = false,
                        )
                        _telemetry.value = snap
                        onResult(snap)
                    }
            }
        }
    }

    private val binder = LocalBinder()
    private lateinit var fusedClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private var prevLat: Double? = null
    private var prevLon: Double? = null
    private var prevAltFt: Double? = null
    private var smoothedGrade: Double = 0.0

    inner class LocalBinder : Binder() {
        fun getService(): TripTrackingService = this@TripTrackingService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        ensureNotificationChannel()
        startForeground(NOTIF_ID, buildNotification(_telemetry.value))
        startGpsUpdates()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_TRACKING) {
            LocalStorage(this).continuousAutoSync = false
            onStoppedFromNotification?.invoke()
            stopTrackingAndSelf()
            return START_NOT_STICKY
        }
        startGpsUpdates()
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!LocalStorage(this).continuousAutoSync) {
            stopTrackingAndSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun stopTrackingAndSelf() {
        locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        locationCallback = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startGpsUpdates() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return

        if (locationCallback != null) return

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 3000L)
            .setMinUpdateDistanceMeters(15f)
            .setWaitForAccurateLocation(false)
            .build()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                // If user has simulation mode enabled, don't overwrite simulated route GPS
                if (_telemetry.value.isSimulated) return

                val speedMph = if (loc.hasSpeed()) loc.speed * 2.236936 else 0.0
                val bearing = if (loc.hasBearing()) loc.bearing.toDouble() else _telemetry.value.bearingDeg
                val altFt = if (loc.hasAltitude()) loc.altitude * 3.28084 else _telemetry.value.altitudeFt

                val pLat = prevLat
                val pLon = prevLon
                val pAlt = prevAltFt
                if (pLat != null && pLon != null && pAlt != null && loc.hasAltitude()) {
                    val distMi = GeoUtils.milesBetween(pLat, pLon, loc.latitude, loc.longitude)
                    val horizFt = distMi * 5280.0
                    if (horizFt >= 150.0) {
                        val rawGrade = (((altFt - pAlt) / horizFt) * 100.0).coerceIn(-15.0, 15.0)
                        smoothedGrade = 0.35 * rawGrade + 0.65 * smoothedGrade
                        prevLat = loc.latitude
                        prevLon = loc.longitude
                        prevAltFt = altFt
                    }
                } else if (loc.hasAltitude()) {
                    prevLat = loc.latitude
                    prevLon = loc.longitude
                    prevAltFt = altFt
                }

                val snap = TelemetrySnapshot(
                    lat = loc.latitude,
                    lon = loc.longitude,
                    speedMph = speedMph,
                    bearingDeg = bearing,
                    cardinalHeading = GeoUtils.cardinalHeading(bearing),
                    altitudeFt = altFt,
                    gradePercent = smoothedGrade,
                    currentRoadName = _telemetry.value.currentRoadName,
                    accuracyMeters = loc.accuracy,
                    timestampEpochMs = System.currentTimeMillis(),
                    isSimulated = false,
                )
                _telemetry.value = snap
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIF_ID, buildNotification(snap))
            }
        }

        try {
            fusedClient.requestLocationUpdates(request, locationCallback!!, Looper.getMainLooper())
        } catch (_: SecurityException) {
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(
            CHANNEL_ID,
            "RoadPilot Live Trip Tracking",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Tracks GPS speed, heading, and proactive weather/rest guidance"
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(snap: TelemetrySnapshot): Notification {
        val tapIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TripTrackingService::class.java).setAction(ACTION_STOP_TRACKING),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("RoadPilot US • ${snap.speedMph.roundToInt()} mph ${snap.cardinalHeading}")
            .setContentText(latestNotificationHeadline)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(tapIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Auto-Sync & GPS", stopIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        locationCallback = null
        _isRunning.value = false
        super.onDestroy()
    }
}
