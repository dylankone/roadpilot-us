package com.roadpilot.us.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roadpilot.us.domain.model.OptimizationScenario
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.RestStop
import com.roadpilot.us.ui.NavigationIntentHelper
import com.roadpilot.us.ui.RoadPilotUiState
import com.roadpilot.us.ui.theme.AmberWarn
import com.roadpilot.us.ui.theme.CockpitBorder
import com.roadpilot.us.ui.theme.CockpitCard
import com.roadpilot.us.ui.theme.CrimsonAlert
import com.roadpilot.us.ui.theme.CyanAccent
import com.roadpilot.us.ui.theme.EmeraldSafe
import com.roadpilot.us.ui.theme.SlateMuted
import kotlin.math.roundToInt

@Composable
fun StopsScreen(
    state: RoadPilotUiState,
    onSimulateStop: (RestStop, Int) -> OptimizationScenario?,
    showFuelTabToggle: Boolean = false,
    onRefreshFuel: () -> Unit = {},
    onResetFuelFull: () -> Unit = {},
    onRefreshStops: () -> Unit = {},
    onRefreshFood: () -> Unit = {},
    onSpeakText: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var subMode by remember { mutableIntStateOf(0) } // 0 = Rest Areas (200 mi), 1 = Gas & Prices, 2 = Food
    if (showFuelTabToggle && subMode == 1) {
        Column(modifier = Modifier.fillMaxSize()) {
            StopsSubModeRow(
                subMode = 1,
                onSelect = { subMode = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            )
            FuelScreen(state = state, onRefreshFuel = onRefreshFuel, onResetFuelFull = onResetFuelFull)
        }
        return
    }
    if (showFuelTabToggle && subMode == 2) {
        Column(modifier = Modifier.fillMaxSize()) {
            StopsSubModeRow(
                subMode = 2,
                onSelect = { subMode = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            )
            FoodScreen(state = state, onRefreshFood = onRefreshFood, onSpeakText = onSpeakText)
        }
        return
    }

    val stops = state.intelligence?.upcomingStops ?: state.freeDriveStops
    var preview by remember { mutableStateOf<OptimizationScenario?>(null) }

    LaunchedEffect(Unit) {
        if (stops.isEmpty() && !state.isRefreshingTrip) {
            onRefreshStops()
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        if (showFuelTabToggle) {
            StopsSubModeRow(
                subMode = 0,
                onSelect = { subMode = it },
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "REST AREAS & 24H TRUCK STOPS (UP TO 200 MI • ${stops.size})",
                style = MaterialTheme.typography.labelMedium,
                color = SlateMuted,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(onClick = onRefreshStops, enabled = !state.isRefreshingTrip) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Stops", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Refresh")
            }
        }
        Spacer(Modifier.height(8.dp))

        if (preview != null) {
            val p = preview!!
            Card(
                colors = CardDefaults.cardColors(containerColor = CyanAccent.copy(alpha = 0.14f)),
                border = BorderStroke(1.dp, CyanAccent),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(p.title, style = MaterialTheme.typography.titleMedium, color = CyanAccent)
                    Text(p.headline, style = MaterialTheme.typography.bodyMedium)
                    Text(p.rationale, style = MaterialTheme.typography.bodyMedium, color = SlateMuted)
                }
            }
        }

        if (stops.isEmpty()) {
            Text(
                "No rest areas loaded yet. Tap Refresh above to pull rest areas & truck stops up to 200 miles.",
                color = SlateMuted,
            )
            return
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(stops, key = { it.id }) { stop ->
                val ruleColor = when (stop.overnightRule.status) {
                    OvernightStatus.ALLOWED -> EmeraldSafe
                    OvernightStatus.TIME_LIMITED -> AmberWarn
                    OvernightStatus.PROHIBITED -> CrimsonAlert
                }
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
                                Text(stop.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${stop.distanceAheadMiles.roundToInt()} mi ahead • ${stop.type.name.replace('_', ' ')}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CyanAccent,
                                )
                            }
                            Surface(
                                color = ruleColor.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = "${stop.overnightRule.stateCode} ${stop.overnightRule.status.name.replace('_', ' ')}",
                                    color = ruleColor,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }

                        Text(stop.overnightRule.summary, style = MaterialTheme.typography.bodyMedium, color = SlateMuted)

                        val amenities = buildList {
                            if (stop.hasFuel) add("Fuel")
                            if (stop.hasFood) add("Food")
                            if (stop.hasShowers) add("Showers")
                        }.joinToString(" • ")
                        if (amenities.isNotBlank()) {
                            Text("Amenities: $amenities", style = MaterialTheme.typography.labelMedium, color = EmeraldSafe)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2, 4, 6).forEach { hrs ->
                                FilledTonalButton(onClick = { preview = onSimulateStop(stop, hrs) }) {
                                    Text("What if ${hrs}h?")
                                }
                            }
                        }

                        Button(
                            onClick = {
                                NavigationIntentHelper.openInGoogleMaps(context, stop.lat, stop.lon, stop.name)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldSafe,
                                contentColor = Color(0xFF052E16),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Navigate to Stop in Google Maps")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StopsSubModeRow(
    subMode: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = subMode == 0,
            onClick = { onSelect(0) },
            label = { Text("Rest Areas (200 mi)") },
        )
        FilterChip(
            selected = subMode == 1,
            onClick = { onSelect(1) },
            label = { Text("Gas & Prices") },
        )
        FilterChip(
            selected = subMode == 2,
            onClick = { onSelect(2) },
            label = { Text("Food") },
        )
    }
}
