package com.roadpilot.us.auto

import android.content.Intent
import android.net.Uri
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarColor
import androidx.car.app.model.Pane
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import java.util.Locale

/**
 * Detail card for a selected closure, camera, rest area, or fuel station on Android Auto
 * with a one-tap handoff to Google Maps turn-by-turn navigation.
 */
class CarPlaceDetailScreen(
    carContext: CarContext,
    private val entry: CarPoiEntry,
) : Screen(carContext) {

    override fun onGetTemplate(): Template {
        val paneBuilder = Pane.Builder()
            .addRow(
                Row.Builder()
                    .setTitle(entry.subtitle)
                    .addText(String.format(Locale.US, "%.1f miles from truck", entry.distanceMiles))
                    .build()
            )
            .addRow(
                Row.Builder()
                    .setTitle("Details")
                    .addText(entry.detailLine)
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Navigate (Google Maps)")
                    .setBackgroundColor(CarColor.GREEN)
                    .setOnClickListener {
                        val navUri = Uri.parse(
                            String.format(
                                Locale.US,
                                "geo:0,0?q=%.6f,%.6f(%s)",
                                entry.lat,
                                entry.lon,
                                Uri.encode(entry.title),
                            )
                        )
                        val navIntent = Intent(CarContext.ACTION_NAVIGATE, navUri)
                        runCatching { carContext.startCarApp(navIntent) }
                    }
                    .build()
            )

        return PaneTemplate.Builder(paneBuilder.build())
            .setTitle(entry.title)
            .setHeaderAction(Action.BACK)
            .build()
    }
}
