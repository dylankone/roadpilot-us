package com.roadpilot.us.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.roadpilot.us.BuildConfig
import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.util.AutoSyncPolicy
import com.roadpilot.us.domain.util.DriveTimerTracker
import com.roadpilot.us.ui.NavigationIntentHelper
import com.roadpilot.us.ui.RoadPilotUiState
import com.roadpilot.us.ui.theme.AmberWarn
import com.roadpilot.us.ui.theme.CockpitBorder
import com.roadpilot.us.ui.theme.CockpitCard
import com.roadpilot.us.ui.theme.CrimsonAlert
import com.roadpilot.us.ui.theme.CyanAccent
import com.roadpilot.us.ui.theme.EmeraldSafe
import com.roadpilot.us.ui.theme.SlateMuted
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun CockpitScreen(
    state: RoadPilotUiState,
    onRefresh: () -> Unit,
    onSpeakRecommendation: (String) -> Unit,
    onVoiceAsk: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenRouteSetup: () -> Unit,
    onClearRoute: () -> Unit,
    onToggleVoice: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onToggleProactiveAlerts: () -> Unit,
    onToggleAvoidCameras: () -> Unit,
    onResetFuelFull: () -> Unit,
    onResetDriveTimer: () -> Unit,
    onDismissAutoAlert: () -> Unit,
    onToggleContinuousSync: () -> Unit = {},
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    val intel = state.intelligence
    val snap = state.telemetry
    val top = intel?.topRecommendation

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Master Battery / Auto-Sync Mode Card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (state.continuousAutoSync) EmeraldSafe.copy(alpha = 0.12f) else CockpitCard,
            ),
            border = BorderStroke(1.2.dp, if (state.continuousAutoSync) EmeraldSafe else CockpitBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (state.continuousAutoSync) "ROAD TRIP AUTO-SYNC: ON" else "BATTERY STANDBY: AUTO-SYNC OFF",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (state.continuousAutoSync) EmeraldSafe else AmberWarn,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (state.continuousAutoSync) {
                            "Live GPS + auto-syncing weather, stops, gas & closures"
                        } else {
                            "Zero background battery • GPS & auto-sync stopped"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateMuted,
                    )
                }
                Switch(
                    checked = state.continuousAutoSync,
                    onCheckedChange = { onToggleContinuousSync() },
                )
            }
        }

        // Status banner + refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val syncTag = if (state.continuousAutoSync) {
                    "Auto-Sync ${AutoSyncPolicy.formatSyncAge(state.lastLiveSyncEpochMs)}"
                } else {
                    "Auto-Sync OFF"
                }
                Text(
                    text = (if (snap.isSimulated) "SIMULATED DRIVE" else "LIVE GPS TELEMETRY") + " • $syncTag",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (snap.isSimulated) AmberWarn else EmeraldSafe,
                )
                Text(
                    text = state.statusBanner,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                )
            }
            FilledTonalButton(onClick = onRefresh, enabled = !state.isRefreshingTrip) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isRefreshingTrip) "Syncing" else "Sync")
            }
        }

        if (state.isRefreshingTrip) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanAccent)
        }

        // Dash-Mount Quick Controls Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.autoSpeak,
                onClick = onToggleVoice,
                leadingIcon = {
                    Icon(
                        if (state.autoSpeak) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text(if (state.autoSpeak) "Voice: ON" else "Voice: OFF") },
            )
            FilterChip(
                selected = state.keepScreenOn,
                onClick = onToggleKeepScreenOn,
                leadingIcon = { Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (state.keepScreenOn) "Dash Awake: ON" else "Dash Awake: OFF") },
            )
            FilterChip(
                selected = state.proactiveSpokenAlerts,
                onClick = onToggleProactiveAlerts,
                leadingIcon = { Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (state.proactiveSpokenAlerts) "Auto-Alerts: ON" else "Auto-Alerts: OFF") },
            )
            FilterChip(
                selected = state.avoidCamerasMode,
                onClick = onToggleAvoidCameras,
                label = { Text(if (state.avoidCamerasMode) "Avoid Cams: ON" else "Avoid Cams") },
            )
            FilterChip(
                selected = state.continuousAutoSync,
                onClick = onToggleContinuousSync,
                label = { Text(if (state.continuousAutoSync) "Auto-Sync: ON" else "Auto-Sync: OFF") },
            )
            val camStateCode = state.scannerLocation?.stateCode?.ifBlank { null }
                ?: UsRoadKnowledge.stateBoundsEstimate(snap.lat, snap.lon)
            val (_, dotCamsUrl) = UsRoadKnowledge.dotTrafficCamPortal(camStateCode)
            FilledTonalButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dotCamsUrl))) }
            }) {
                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("$camStateCode DOT Cams")
            }
            FilledTonalButton(onClick = onOpenRouteSetup) {
                Icon(Icons.Default.Route, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (state.hasActiveRoute) "Edit Route" else "Set Route")
            }
            if (state.hasActiveRoute) {
                FilledTonalButton(onClick = onClearRoute) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Remove Route")
                }
            }
        }

        // Last Auto-Alert Banner
        state.lastAutoAlert?.let { autoMsg ->
            Card(
                colors = CardDefaults.cardColors(containerColor = AmberWarn.copy(alpha = 0.16f)),
                border = BorderStroke(1.dp, AmberWarn),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = autoMsg,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismissAutoAlert, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = SlateMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Speed / Heading / Deadline Slack HUD
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, CockpitBorder),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("SPEED", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                    Text(
                        "${snap.speedMph.roundToInt()} mph",
                        style = MaterialTheme.typography.displaySmall,
                        color = CyanAccent,
                    )
                    Text(
                        "Heading ${snap.cardinalHeading} (${snap.bearingDeg.roundToInt()}°)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val roadLabel = state.currentRoadName.ifBlank { "Highway / Local Road" }
                    val gradeDir = when {
                        snap.gradePercent >= 1.0 -> "+${"%.1f".format(snap.gradePercent)}% Up"
                        snap.gradePercent <= -1.0 -> "${"%.1f".format(snap.gradePercent)}% Down"
                        else -> "Level (${"%.1f".format(snap.gradePercent)}%)"
                    }
                    Text(
                        text = "$roadLabel • ${snap.altitudeFt.roundToInt()} ft ($gradeDir)",
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateMuted,
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    val locState = state.scannerLocation?.stateCode?.ifBlank { null } ?: "US"
                    val county = state.scannerLocation?.city?.ifBlank { null } ?: "Interstate Corridor"
                    Surface(
                        color = CyanAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = "$county, $locState",
                            color = CyanAccent,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (top != null) {
                        val slackColor = if (top.hitsDeadline) EmeraldSafe else CrimsonAlert
                        val hr = abs(top.slackMinutes) / 60
                        val min = abs(top.slackMinutes) % 60
                        val prefix = if (top.slackMinutes >= 0) "Buffer +" else "Late -"
                        Text(
                            text = "$prefix${hr}h ${min}m",
                            style = MaterialTheme.typography.headlineSmall,
                            color = slackColor,
                        )
                        Text("vs target arrival", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                    } else {
                        Surface(
                            color = EmeraldSafe.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = "FREE-DRIVE MODE",
                                color = EmeraldSafe,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            // Current Weather Strip inside Telemetry Card
            state.currentWeather?.let { cw ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Cloud, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${cw.tempF.roundToInt()}°F • ${cw.conditionLabel}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = state.crosswindInfo?.summary
                            ?: "Wind ${cw.windMph.roundToInt()} (gust ${cw.windGustMph.roundToInt()}) mph ${cw.windDirectionCardinal}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = when (state.crosswindInfo?.severity) {
                            "SEVERE", "HIGH" -> CrimsonAlert
                            "MODERATE" -> AmberWarn
                            else -> if (cw.isFreezingRisk || cw.windGustMph >= 35.0) AmberWarn else SlateMuted
                        },
                    )
                }
            }

            // Auto-Fuel Range + Drive Timer Strip
            val fuelPct = state.config.currentFuelPercent.roundToInt()
            val fuelLeftMi = (state.config.vehicleRangeMiles * (state.config.currentFuelPercent / 100.0)).roundToInt()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tank: $fuelPct% (~$fuelLeftMi mi) • Roll ${DriveTimerTracker.formatDuration(state.driveTimer.continuousDriveSeconds)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.driveTimer.breakRecommended || fuelPct <= 22) AmberWarn else CyanAccent,
                    )
                    Text(
                        text = "Today Driving: ${DriveTimerTracker.formatDuration(state.driveTimer.todayTotalDriveSeconds)}" +
                            (if (state.driveTimer.breakRecommended) " • Break recommended!" else ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateMuted,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalButton(onClick = onResetFuelFull) {
                        Text("Filled Up")
                    }
                    FilledTonalButton(onClick = onResetDriveTimer) {
                        Text("Break")
                    }
                }
            }
        }

        // Primary Tactical Recommendation Card
        if (top != null) {
            val accent = when {
                !top.hitsDeadline -> CrimsonAlert
                top.peakStormScore >= 55 -> AmberWarn
                else -> EmeraldSafe
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitCard),
                border = BorderStroke(1.5.dp, accent),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = accent)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "TACTICAL CO-PILOT PLAN",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        FilledTonalButton(
                            onClick = { onSpeakRecommendation("${top.headline} ${top.rationale}") },
                            enabled = state.autoSpeak,
                        ) {
                            Icon(
                                if (state.autoSpeak) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = "Speak",
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (state.autoSpeak) "Read" else "Muted")
                        }
                    }

                    Text(
                        text = top.headline,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = top.rationale,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(onClick = onOpenTimeline) {
                            Text("Compare ${intel.scenarios.size} Scenarios")
                        }
                        top.stopTarget?.let { stop ->
                            Button(
                                onClick = {
                                    NavigationIntentHelper.openInGoogleMaps(context, stop.lat, stop.lon, stop.name)
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldSafe,
                                    contentColor = Color(0xFF052E16),
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Maps Nav")
                            }
                        }
                    }
                }
            }
        } else {
            // Free-Drive Mode: What's Coming Towards the Truck
            state.incomingWeather?.let { inc ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.5.dp, CyanAccent),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "WHAT'S COMING TOWARDS THE TRUCK",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanAccent,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(inc.headline, style = MaterialTheme.typography.titleMedium)
                        (inc.nextHoursAtTruck + inc.aheadPoints).take(6).forEach { pt ->
                            val rColor = when {
                                pt.stormSeverityScore >= 60 -> CrimsonAlert
                                pt.stormSeverityScore >= 30 -> AmberWarn
                                else -> EmeraldSafe
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "${pt.label}: ${pt.tempF.roundToInt()}°F ${pt.conditionLabel} (gust ${pt.windGustMph.roundToInt()} mph)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateMuted,
                                    modifier = Modifier.weight(1f),
                                )
                                Text("${pt.stormSeverityScore}/100", color = rColor, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Giant Hands-Free Push-To-Talk Button
        Button(
            onClick = onVoiceAsk,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.isListening) CrimsonAlert else CyanAccent,
                contentColor = Color(0xFF041421),
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
        ) {
            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (state.isListening) {
                    "Listening... ${state.partialTranscript}".trim()
                } else {
                    "PUSH TO TALK • ASK ROADPILOT"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }

        // Active NWS Alerts (Route or Free-Drive)
        val alerts = intel?.activeAlerts ?: state.incomingWeather?.alerts.orEmpty()
        if (alerts.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = CrimsonAlert.copy(alpha = 0.14f)),
                border = BorderStroke(1.dp, CrimsonAlert),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = CrimsonAlert)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "ACTIVE NOAA / NWS ALERTS (${alerts.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = CrimsonAlert,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    alerts.take(3).forEach { alert ->
                        Text(
                            text = "• ${alert.event}: ${alert.headline}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Live Road Closures & Incidents + Flock/ALPR Cameras
        if (state.roadIncidents.isNotEmpty()) {
            val hasClosure = state.roadIncidents.any { it.isFullClosure }
            Card(
                colors = CardDefaults.cardColors(containerColor = (if (hasClosure) CrimsonAlert else AmberWarn).copy(alpha = 0.14f)),
                border = BorderStroke(1.dp, if (hasClosure) CrimsonAlert else AmberWarn),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        "LIVE ROAD CLOSURES & INCIDENTS (${state.roadIncidents.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hasClosure) CrimsonAlert else AmberWarn,
                        fontWeight = FontWeight.Bold,
                    )
                    state.roadIncidents.take(4).forEach { inc ->
                        val tag = if (inc.isFullClosure) "CLOSED" else inc.type.replace('_', ' ')
                        Text("• [$tag] ${inc.roadName} (${inc.distanceMiles.roundToInt()} mi): ${inc.description}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (state.surveillanceCameras.isNotEmpty() || state.cameraAvoidanceNote != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitCard),
                border = BorderStroke(1.dp, Color(0xFFE879F9).copy(alpha = 0.7f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "FLOCK / ALPR & TRAFFIC CAMERAS (${state.surveillanceCameras.size} nearby)",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFE879F9),
                        fontWeight = FontWeight.Bold,
                    )
                    state.cameraAvoidanceNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = EmeraldSafe) }
                    state.surveillanceCameras.take(3).forEach { c ->
                        Text("• ${c.type} (${c.operatorName}) — ${"%.1f".format(c.distanceMiles)} mi", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                    }
                }
            }
        }

        // Fuel, Mountain Passes, Scanner Law & State Advisories
        if (intel != null) {
            val advisories = buildList {
                intel.fuelWarnings.forEach { add(Triple(Icons.Default.LocalGasStation, AmberWarn, it)) }
                intel.mountainPassWarnings.forEach { add(Triple(Icons.Default.Terrain, AmberWarn, it)) }
                if (BuildConfig.ENABLE_SCANNER_AND_COBRA) {
                    intel.scannerLawWarning?.let { add(Triple(Icons.Default.Security, CrimsonAlert, it)) }
                }
                intel.stateTransitionNote?.let { add(Triple(Icons.Default.LocalGasStation, CyanAccent, it)) }
            }
            if (advisories.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, CockpitBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "CORRIDOR MENTAL-MATH ADVISORIES",
                            style = MaterialTheme.typography.labelMedium,
                            color = SlateMuted,
                        )
                        advisories.forEach { (icon, tint, msg) ->
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(msg, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
