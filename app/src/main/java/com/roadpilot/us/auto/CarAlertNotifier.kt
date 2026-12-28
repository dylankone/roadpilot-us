package com.roadpilot.us.auto

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.car.app.notification.CarAppExtender
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.roadpilot.us.MainActivity

/**
 * Posts high-importance notifications extended with CarAppExtender so road closures,
 * NWS alerts, camera warnings, and pull-off guidance surface on Android Auto even
 * when Google Maps or another app is full-screen on the head unit.
 */
object CarAlertNotifier {
    private const val CHANNEL_ID = "roadpilot_car_alerts"

    fun postAlert(context: Context, title: String, message: String, key: String = title) {
        if (message.isBlank()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "RoadPilot Car Alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Heads-up storm, road closure, camera, and pull-over alerts for Android Auto"
        }
        nm.createNotificationChannel(channel)

        val tapIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val carExtender = CarAppExtender.Builder()
            .setContentTitle(title)
            .setContentText(message)
            .setImportance(NotificationManagerCompat.IMPORTANCE_HIGH)
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tapIntent)
            .extend(carExtender)
            .build()

        val notifId = 4100 + (key.hashCode() and 0xFF)
        nm.notify(notifId, notification)
    }
}
