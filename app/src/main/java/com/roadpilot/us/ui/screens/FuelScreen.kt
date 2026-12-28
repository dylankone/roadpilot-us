package com.roadpilot.us.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.ui.NavigationIntentHelper
import com.roadpilot.us.ui.RoadPilotUiState
import com.roadpilot.us.ui.theme.AmberWarn
import com.roadpilot.us.ui.theme.CockpitBorder
import com.roadpilot.us.ui.theme.CockpitCard
import com.roadpilot.us.ui.theme.CyanAccent
import com.roadpilot.us.ui.theme.EmeraldSafe
import com.roadpilot.us.ui.theme.SlateMuted
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FuelScreen(
    state: RoadPilotUiState,
    onRefreshFuel: () -> Unit,
    onResetFuelFull: () -> Unit,
) {
    val context = LocalContext.current
    var dieselOnly by remember { mutableStateOf(false) }
    var sortByPrice by remember { mutableStateOf(false) }

    val rawStations = state.nearbyFuelStations
    LaunchedEffect(Unit) {
        if (rawStations.isEmpty() && !state.isLoadingFuel) {
            onRefreshFuel()
        }
    }
    val filtered = remember(rawStations, dieselOnly, sortByPrice) {
        val base = if (dieselOnly) rawStations.filter { it.hasDiesel } else rawStations
        if (sortByPrice) base.sortedBy { if (dieselOnly) it.estDieselPrice else it.estRegularPrice }
        else base.sortedBy { it.distanceMiles }
    }

    val stateCode = state.scannerLocation?.stateCode?.ifBlank { null }
        ?: UsRoadKnowledge.stateBoundsEstimate(state.telemetry.lat, state.telemetry.lon)
    val (avgReg, avgDiesel, avgNote) = UsRoadKnowledge.estimateStationPrices(stateCode, "")

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "NEAREST GAS STATIONS & PRICES (${filtered.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateMuted,
                )
                Text(
                    "$avgNote: Reg $${"%.2f".format(avgReg)} • Diesel $${"%.2f".format(avgDiesel)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AmberWarn,
                )
            }
            FilledTonalButton(onClick = onRefreshFuel, enabled = !state.isLoadingFuel) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (state.isLoadingFuel) "Loading" else "Refresh")
            }
        }

        if (state.isLoadingFuel) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanAccent)
        }

        Spacer(Modifier.height(8.dp))

        // Auto-Tracked Fuel Range & Filled Up Reset Card
        val fuelPct = state.config.currentFuelPercent.roundToInt()
        val fuelLeftMi = (state.config.vehicleRangeMiles * (state.config.currentFuelPercent / 100.0)).roundToInt()
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, if (fuelPct <= 22) AmberWarn else CockpitBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AUTO-TRACKED TANK", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                    Text("$fuelPct% (~$fuelLeftMi mi remaining)", style = MaterialTheme.typography.titleMedium, color = CyanAccent)
                }
                Button(
                    onClick = onResetFuelFull,
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSafe, contentColor = Color(0xFF052E16)),
                ) {
                    Text("Filled Up (100%)")
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = dieselOnly,
                onClick = { dieselOnly = !dieselOnly },
                label = { Text("Diesel") },
            )
            FilterChip(
                selected = sortByPrice,
                onClick = { sortByPrice = !sortByPrice },
                label = { Text(if (sortByPrice) "Cheapest Est." else "Nearest") },
            )
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = {
                    val gbUrl = String.format(
                        Locale.US,
                        "https://www.gasbuddy.com/home?lat=%.4f&lng=%.4f",
                        state.telemetry.lat,
                        state.telemetry.lon,
                    )
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(gbUrl))) }
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Live GasBuddy")
            }
        }

        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Text(
                "No fuel stations loaded yet. Tap Refresh to pull nearby gas stations & truck stops around your GPS.",
                color = SlateMuted,
            )
            return
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filtered, key = { it.id }) { st ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, CockpitBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.LocalGasStation, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(st.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    "${"%.1f".format(st.distanceMiles)} mi away • ${st.stateCode}" +
                                        (if (st.is24Hours) " • 24H" else ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CyanAccent,
                                )
                                if (st.address.isNotBlank()) {
                                    Text(
                                        st.address,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SlateMuted,
                                    )
                                }
                            }
                            Surface(
                                color = AmberWarn.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        "Reg $${"%.2f".format(st.estRegularPrice)}",
                                        color = AmberWarn,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (st.hasDiesel) {
                                        Text(
                                            "Dsl $${"%.2f".format(st.estDieselPrice)}",
                                            color = EmeraldSafe,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            "${st.priceNote} (tap Live GasBuddy above for exact real-time pump prices)",
                            style = MaterialTheme.typography.labelMedium,
                            color = SlateMuted,
                        )

                        Button(
                            onClick = { NavigationIntentHelper.openInGoogleMaps(context, st.lat, st.lon, st.name) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldSafe,
                                contentColor = Color(0xFF052E16),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Navigate to Station in Google Maps")
                        }
                    }
                }
            }
        }
    }
}
