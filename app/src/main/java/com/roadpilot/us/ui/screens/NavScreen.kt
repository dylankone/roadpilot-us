package com.roadpilot.us.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.RampRight
import androidx.compose.material.icons.filled.RoundaboutRight
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roadpilot.us.domain.model.NavStep
import com.roadpilot.us.ui.NavigationIntentHelper
import com.roadpilot.us.ui.RoadPilotUiState
import com.roadpilot.us.ui.theme.CockpitBorder
import com.roadpilot.us.ui.theme.CockpitCard
import com.roadpilot.us.ui.theme.CyanAccent
import com.roadpilot.us.ui.theme.EmeraldSafe
import com.roadpilot.us.ui.theme.SlateMuted
import kotlin.math.roundToInt

@Composable
fun NavScreen(
    state: RoadPilotUiState,
    onStartQuickNav: (String) -> Unit,
    onClearRoute: () -> Unit,
    onToggleNavVoice: (Boolean) -> Unit,
    onSpeakText: (String) -> Unit,
) {
    val context = LocalContext.current
    var destQuery by remember { mutableStateOf("") }
    val route = state.intelligence?.route
    val steps = route?.navSteps.orEmpty()
    val activeIdx = state.activeNavStepIndex.coerceIn(0, (steps.size - 1).coerceAtLeast(0))
    val currentStep = steps.getOrNull(activeIdx)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Quick Destination Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = destQuery,
                onValueChange = { destQuery = it },
                label = { Text("Where to? (City, address, truck stop)") },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            Button(
                onClick = {
                    if (destQuery.isNotBlank()) {
                        onStartQuickNav(destQuery.trim())
                    }
                },
            ) {
                Icon(Icons.Default.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Go")
            }
        }

        if (state.isRefreshingTrip) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanAccent)
        }

        if (route != null && currentStep != null) {
            // Giant Highway-Sign Next-Turn Banner
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF064E3B)),
                border = BorderStroke(2.dp, EmeraldSafe),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = iconForManeuver(currentStep.maneuverType, currentStep.modifier),
                                contentDescription = null,
                                tint = EmeraldSafe,
                                modifier = Modifier.size(44.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                val distLabel = if (state.distanceToNextTurnMiles < 0.2) {
                                    "${(state.distanceToNextTurnMiles * 5280.0).roundToInt()} ft"
                                } else {
                                    "${"%.1f".format(state.distanceToNextTurnMiles)} mi"
                                }
                                Text(
                                    text = "IN $distLabel",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EmeraldSafe,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = currentStep.instruction,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White,
                                )
                            }
                        }
                        FilterChip(
                            selected = state.navVoiceGuidanceEnabled && state.autoSpeak,
                            onClick = { onToggleNavVoice(!state.navVoiceGuidanceEnabled) },
                            leadingIcon = {
                                Icon(
                                    if (state.navVoiceGuidanceEnabled && state.autoSpeak) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(if (state.navVoiceGuidanceEnabled) "Voice" else "Mute") },
                        )
                    }

                    Text(
                        text = "To: ${route.destinationLabel} (${route.totalMiles.roundToInt()} mi total)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFA7F3D0),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val dest = state.config.destinationLatLon
                                NavigationIntentHelper.openInGoogleMaps(
                                    context = context,
                                    lat = dest.lat,
                                    lon = dest.lon,
                                    label = route.destinationLabel,
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldSafe,
                                contentColor = Color(0xFF052E16),
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Turn-by-Turn in Google Maps")
                        }
                        FilledTonalButton(onClick = { onSpeakText(currentStep.instruction) }) {
                            Text("Read")
                        }
                        OutlinedButton(onClick = onClearRoute) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Full Upcoming Turn-by-Turn Steps List
            val remainingSteps = steps.drop(activeIdx)
            Text(
                "UPCOMING TURNS (${remainingSteps.size} steps)",
                style = MaterialTheme.typography.labelMedium,
                color = SlateMuted,
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(remainingSteps, key = { it.index }) { step ->
                    val isNext = step.index == activeIdx
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isNext) CyanAccent.copy(alpha = 0.14f) else CockpitCard,
                        ),
                        border = BorderStroke(1.dp, if (isNext) CyanAccent else CockpitBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = iconForManeuver(step.maneuverType, step.modifier),
                                contentDescription = null,
                                tint = if (isNext) CyanAccent else SlateMuted,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = step.instruction,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal,
                                )
                                Text(
                                    text = "${"%.1f".format(step.distanceMiles)} mi • ${step.durationMinutes.roundToInt()} min",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateMuted,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Free-Drive Mode (No Active Route)
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitCard),
                border = BorderStroke(1.dp, CockpitBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("TURN-BY-TURN NAVIGATION", style = MaterialTheme.typography.titleMedium, color = CyanAccent)
                    Text(
                        "Enter a destination above and tap Go for built-in voice turn-by-turn directions, or jump straight into Google Maps.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted,
                    )
                    Button(
                        onClick = {
                            val launch = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.maps")
                            if (launch != null) {
                                context.startActivity(launch)
                            } else {
                                NavigationIntentHelper.openInGoogleMaps(
                                    context,
                                    state.telemetry.lat,
                                    state.telemetry.lon,
                                    "Current Location",
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldSafe,
                            contentColor = Color(0xFF052E16),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Google Maps")
                    }
                }
            }

            // Quick Nav Shortcuts to Nearest Fuel & Next Rest Stop
            state.nearbyFuelStations.firstOrNull()?.let { fuel ->
                FilledTonalButton(
                    onClick = { NavigationIntentHelper.openInGoogleMaps(context, fuel.lat, fuel.lon, fuel.name) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Google Maps → Nearest Fuel: ${fuel.name} (${"%.1f".format(fuel.distanceMiles)} mi)")
                }
            }
            state.freeDriveStops.firstOrNull()?.let { stop ->
                FilledTonalButton(
                    onClick = { NavigationIntentHelper.openInGoogleMaps(context, stop.lat, stop.lon, stop.name) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Google Maps → Next Rest Stop: ${stop.name} (${stop.distanceAheadMiles.roundToInt()} mi)")
                }
            }
        }
    }
}

private fun iconForManeuver(type: String, modifier: String): ImageVector {
    val mod = modifier.lowercase()
    return when {
        type == "arrive" -> Icons.Default.Flag
        type == "roundabout" || type == "rotary" -> Icons.Default.RoundaboutRight
        type == "merge" -> Icons.Default.Merge
        type.contains("ramp") -> Icons.Default.RampRight
        type == "fork" -> Icons.Default.ForkRight
        mod.contains("left") -> Icons.Default.TurnLeft
        mod.contains("right") -> Icons.Default.TurnRight
        else -> Icons.Default.Straight
    }
}
