package com.roadpilot.us.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.util.Locale

object NavigationIntentHelper {

    fun openInGoogleMaps(
        context: Context,
        lat: Double,
        lon: Double,
        label: String,
    ) {
        val navUri = Uri.parse(String.format(Locale.US, "google.navigation:q=%.6f,%.6f&mode=d", lat, lon))
        val mapsIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val launched = runCatching {
            context.startActivity(mapsIntent)
            true
        }.getOrDefault(false)

        if (!launched) {
            val geoUri = Uri.parse(
                String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lon, lat, lon, Uri.encode(label))
            )
            val fallbackIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(fallbackIntent)
            }.onFailure {
                Toast.makeText(context, "No maps app available to navigate.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
