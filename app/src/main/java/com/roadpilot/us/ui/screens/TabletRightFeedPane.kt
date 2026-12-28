package com.roadpilot.us.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.roadpilot.us.domain.model.OvernightStatus
import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.TimelinePointEvaluation
import com.roadpilot.us.domain.util.AutoSyncPolicy
import com.roadpilot.us.domain.util.DriveTimerTracker
import com.roadpilot.us.domain.util.GeoUtils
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
fun TabletRightFeedPane(
    state: RoadPilotUiState,
    timeline: List<TimelinePointEvaluation>,
    onSelectScenario: (String) -> Unit,
    onRefresh: () -> Unit,
    onClearRoute: () -> Unit,
    onSpeakRecommendation: (String) -> Unit,
    onResetFuelFull: () -> Unit,
    onResetDriveTimer: () -> Unit,
    onToggleAvoidCameras: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val intel = state.intelligence
    val snap = state.telemetry

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Live Telemetry Header Card
        item {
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
                        Column {
                            val syncTag = if (state.continuousAutoSync) {
                                "Auto-Sync ${AutoSyncPolicy.formatSyncAge(state.lastLiveSyncEpochMs)}"
                            } else {
                                "Auto-Sync OFF"
                            }
                            Text(
                                text = (if (snap.isSimulated) "SIMULATED DRIVE" else "LIVE TELEMETRY") + " • $syncTag",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (snap.isSimulated) AmberWarn else EmeraldSafe,
                            )
                            Text(
                                text = "${snap.speedMph.roundToInt()} mph • ${snap.cardinalHeading} (${snap.bearingDeg.roundToInt()}°)",
                                style = MaterialTheme.typography.headlineSmall,
                                color = CyanAccent,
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
                            val city = state.scannerLocation?.city?.ifBlank { null } ?: "Corridor"
                            Surface(
                                color = CyanAccent.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "$city, $locState",
                                    color = CyanAccent,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (state.hasActiveRoute) {
                                    FilledTonalButton(onClick = onClearRoute) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove Route", modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("No Route")
                                    }
                                }
                                FilledTonalButton(onClick = onRefresh, enabled = !state.isRefreshingTrip) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Sync", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (state.isRefreshingTrip) "Syncing" else "Sync")
                                }
                            }
                        }
                    }

                    state.currentWeather?.let { cw ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Cloud, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "${cw.tempF.roundToInt()}°F • ${cw.conditionLabel}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            val cross = state.crosswindInfo
                            val crossColor = when (cross?.severity) {
                                "SEVERE", "HIGH" -> CrimsonAlert
                                "MODERATE" -> AmberWarn
                                else -> SlateMuted
                            }
                            Text(
                                text = cross?.summary ?: "Wind ${cw.windMph.roundToInt()} mph ${cw.windDirectionCardinal}",
                                style = MaterialTheme.typography.labelMedium,
                                color = crossColor,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    // Auto-Tracked Fuel Range & Drive Timer Strip
                    val fuelLeftMi = (state.config.vehicleRangeMiles * (state.config.currentFuelPercent / 100.0)).roundToInt()
                    val fuelPct = state.config.currentFuelPercent.roundToInt()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Tank: $fuelPct% (~$fuelLeftMi mi) • Roll ${DriveTimerTracker.formatDuration(state.driveTimer.continuousDriveSeconds)} (Today ${DriveTimerTracker.formatDuration(state.driveTimer.todayTotalDriveSeconds)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.driveTimer.breakRecommended || fuelPct <= 20) AmberWarn else SlateMuted,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    val locState = state.scannerLocation?.stateCode?.ifBlank { null }
                        ?: UsRoadKnowledge.stateBoundsEstimate(snap.lat, snap.lon)
                    val (camPortalName, camPortalUrl) = UsRoadKnowledge.dotTrafficCamPortal(locState)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(onClick = onResetFuelFull) {
                            Icon(Icons.Default.LocalGasStation, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Filled Up")
                        }
                        FilledTonalButton(onClick = onResetDriveTimer) {
                            Text(if (state.driveTimer.breakRecommended) "Break Done!" else "Reset Timer")
                        }
                        FilterChip(
                            selected = state.avoidCamerasMode,
                            onClick = onToggleAvoidCameras,
                            label = { Text(if (state.avoidCamerasMode) "Avoid Cams: ON" else "Avoid Cams") },
                        )
                        FilledTonalButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(camPortalUrl))) }
                        }) {
                            Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("$locState DOT Cams")
                        }
                    }

                    state.cameraAvoidanceNote?.let { note ->
                        Text(note, style = MaterialTheme.typography.labelMedium, color = Color(0xFFE879F9))
                    }

                    if (state.isRefreshingTrip) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanAccent)
                    }

                    Text(state.statusBanner, style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                }
            }
        }

        // Live Road Closures & Incidents (shown in both Free-Drive and Route modes)
        if (state.roadIncidents.isNotEmpty()) {
            item {
                val hasClosure = state.roadIncidents.any { it.isFullClosure }
                Card(
                    colors = CardDefaults.cardColors(containerColor = (if (hasClosure) CrimsonAlert else AmberWarn).copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, if (hasClosure) CrimsonAlert else AmberWarn),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = if (hasClosure) CrimsonAlert else AmberWarn, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "LIVE ROAD CLOSURES & INCIDENTS (${state.roadIncidents.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (hasClosure) CrimsonAlert else AmberWarn,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        state.roadIncidents.take(4).forEach { inc ->
                            val tag = if (inc.isFullClosure) "CLOSED" else inc.type.replace('_', ' ')
                            Text(
                                "• [$tag] ${inc.roadName} (${inc.distanceMiles.roundToInt()} mi): ${inc.description}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }

        // Flock / ALPR Surveillance Cameras Summary
        if (state.surveillanceCameras.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, Color(0xFFE879F9).copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "FLOCK / ALPR & TRAFFIC CAMERAS (${state.surveillanceCameras.size} nearby)",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFE879F9),
                            fontWeight = FontWeight.Bold,
                        )
                        state.surveillanceCameras.take(3).forEach { c ->
                            Text(
                                "• ${c.type} (${c.operatorName}) — ${"%.1f".format(c.distanceMiles)} mi",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateMuted,
                            )
                        }
                    }
                }
            }
        }

        // Cobra / Drive Smarter Recent Radar Reports (tablet flavor only)
        if (BuildConfig.ENABLE_SCANNER_AND_COBRA && state.radarAlerts.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFF5722).copy(alpha = 0.14f)),
                    border = BorderStroke(1.dp, Color(0xFFFF5722)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Radar, contentDescription = null, tint = Color(0xFFFF5722), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("COBRA / DRIVE SMARTER ALERTS (${state.radarAlerts.size})", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFF5722), fontWeight = FontWeight.Bold)
                        }
                        state.radarAlerts.take(3).forEach { r ->
                            Text("• ${r.bandOrType} (${r.source}): ${r.message}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        if (intel == null) {
            // Free-Drive Mode Right Scrolling Feed
            state.incomingWeather?.let { inc ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CockpitCard),
                        border = BorderStroke(1.5.dp, CyanAccent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("WHAT'S COMING TOWARDS THE TRUCK", style = MaterialTheme.typography.labelMedium, color = CyanAccent, fontWeight = FontWeight.Bold)
                            Text(inc.headline, style = MaterialTheme.typography.titleMedium)
                            if (inc.alerts.isNotEmpty()) {
                                inc.alerts.take(2).forEach { a ->
                                    Text("⚠ ${a.event}: ${a.headline}", color = CrimsonAlert, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
                item {
                    Text("INCOMING SECTORS & NEXT 3 HOURS", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                }
                items(inc.nextHoursAtTruck + inc.aheadPoints) { pt ->
                    val sevColor = when {
                        pt.stormSeverityScore >= 60 -> CrimsonAlert
                        pt.stormSeverityScore >= 30 -> AmberWarn
                        else -> EmeraldSafe
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CockpitCard),
                        border = BorderStroke(1.dp, CockpitBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("${pt.label} (~${pt.etaMinutes}m)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("${pt.stormSeverityScore}/100", color = sevColor, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                "${pt.tempF.roundToInt()}°F • ${pt.conditionLabel} • Gust ${pt.windGustMph.roundToInt()} mph",
                                style = MaterialTheme.typography.labelMedium,
                                color = SlateMuted,
                            )
                        }
                    }
                }
            }

            // Nearest Gas Station Highlight
            state.nearbyFuelStations.firstOrNull()?.let { fuel ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CockpitCard),
                        border = BorderStroke(1.dp, AmberWarn),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("NEAREST FUEL: ${fuel.name}", style = MaterialTheme.typography.labelMedium, color = AmberWarn, fontWeight = FontWeight.Bold)
                                Text(
                                    "${"%.1f".format(fuel.distanceMiles)} mi • Reg $${"%.2f".format(fuel.estRegularPrice)} / Dsl $${"%.2f".format(fuel.estDieselPrice)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            FilledTonalButton(onClick = { NavigationIntentHelper.openInGoogleMaps(context, fuel.lat, fuel.lon, fuel.name) }) {
                                Text("Nav")
                            }
                        }
                    }
                }
            }

            // 200-Mile Rest Areas in Free-Drive Mode
            item {
                Text("REST AREAS & TRUCK STOPS (UP TO 200 MI • ${state.freeDriveStops.size})", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
            }
            items(state.freeDriveStops.take(12), key = { it.id }) { stop ->
                val ruleColor = when (stop.overnightRule.status) {
                    OvernightStatus.ALLOWED -> EmeraldSafe
                    OvernightStatus.TIME_LIMITED -> AmberWarn
                    OvernightStatus.PROHIBITED -> CrimsonAlert
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, CockpitBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stop.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${stop.distanceAheadMiles.roundToInt()} mi • ${stop.overnightRule.stateCode} ${stop.overnightRule.status.name.replace('_', ' ')}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ruleColor,
                            )
                        }
                        FilledTonalButton(onClick = { NavigationIntentHelper.openInGoogleMaps(context, stop.lat, stop.lon, stop.name) }) {
                            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Nav")
                        }
                    }
                }
            }
            return@LazyColumn
        }

        val activeId = state.selectedScenarioId ?: intel.topRecommendation.id
        val selectedScenario = intel.scenarios.firstOrNull { it.id == activeId } ?: intel.topRecommendation

        // 2. Live Scenario Switcher Chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("LIVE OPTIONS", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    intel.scenarios.forEach { scenario ->
                        FilterChip(
                            selected = scenario.id == activeId,
                            onClick = { onSelectScenario(scenario.id) },
                            label = { Text(scenario.title) },
                        )
                    }
                }
            }
        }

        // 3. Tactical Pull-Off / Continue Verdict Card
        item {
            val currentMile = GeoUtils.nearestRouteMile(snap.lat, snap.lon, intel.route.samplePoints)
            val next3Peak = timeline
                .filter { it.samplePoint.cumulativeMiles >= currentMile - 5.0 }
                .take(3)
                .maxOfOrNull { it.stormSeverityScore } ?: 0

            val shouldPullOff = (selectedScenario.type == ScenarioType.PULL_OVER_WAIT ||
                selectedScenario.type == ScenarioType.SLEEP_AT_STOP) && selectedScenario.stopTarget != null

            val verdictColor = when {
                !selectedScenario.hitsDeadline -> CrimsonAlert
                shouldPullOff -> AmberWarn
                next3Peak >= 55 -> CrimsonAlert
                else -> EmeraldSafe
            }
            val verdictLabel = when {
                shouldPullOff -> "PULL OFF RECOMMENDED"
                next3Peak >= 55 -> "STORM CELL AHEAD — REVIEW PULL-OFF"
                else -> "CONTINUE TO NEXT CHECKPOINTS"
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitCard),
                border = BorderStroke(1.5.dp, verdictColor),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = verdictColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = verdictLabel,
                                color = verdictColor,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                        FilledTonalButton(
                            onClick = { onSpeakRecommendation("${selectedScenario.headline} ${selectedScenario.rationale}") },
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

                    Text(selectedScenario.headline, style = MaterialTheme.typography.titleMedium)
                    Text(selectedScenario.rationale, style = MaterialTheme.typography.bodyMedium, color = SlateMuted)

                    val slackSign = if (selectedScenario.slackMinutes >= 0) "+" else "-"
                    val slackHr = abs(selectedScenario.slackMinutes) / 60
                    val slackMin = abs(selectedScenario.slackMinutes) % 60
                    Text(
                        text = "Peak Risk: ${selectedScenario.peakStormScore}/100 • Buffer: $slackSign${slackHr}h ${slackMin}m",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selectedScenario.hitsDeadline) EmeraldSafe else CrimsonAlert,
                        fontWeight = FontWeight.SemiBold,
                    )

                    selectedScenario.stopTarget?.let { stop ->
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
                            Text("Maps Nav → ${stop.name} (${stop.distanceAheadMiles.roundToInt()} mi)")
                        }
                    }
                }
            }
        }

        // 4. Active Alerts & Corridor Warnings
        val hasWarnings = intel.activeAlerts.isNotEmpty() ||
            intel.fuelWarnings.isNotEmpty() ||
            intel.mountainPassWarnings.isNotEmpty() ||
            (BuildConfig.ENABLE_SCANNER_AND_COBRA && intel.scannerLawWarning != null)
        if (hasWarnings) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, if (intel.activeAlerts.isNotEmpty()) CrimsonAlert else CockpitBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (intel.activeAlerts.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = CrimsonAlert, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("NWS ALERTS (${intel.activeAlerts.size})", style = MaterialTheme.typography.labelMedium, color = CrimsonAlert)
                            }
                            intel.activeAlerts.take(2).forEach { a ->
                                Text("• ${a.event}: ${a.headline}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        intel.fuelWarnings.forEach {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Default.LocalGasStation, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(it, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        intel.mountainPassWarnings.forEach {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Default.Terrain, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(it, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (BuildConfig.ENABLE_SCANNER_AND_COBRA) {
                            intel.scannerLawWarning?.let {
                                Row(verticalAlignment = Alignment.Top) {
                                    Icon(Icons.Default.Security, contentDescription = null, tint = CrimsonAlert, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(it, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Scrolling Time-Shifted Checkpoints
        item {
            Text(
                "TIME-SHIFTED CHECKPOINTS (${timeline.size})",
                style = MaterialTheme.typography.labelMedium,
                color = SlateMuted,
            )
        }

        items(timeline, key = { it.samplePoint.index }) { item ->
            val sevColor = when {
                item.stormSeverityScore >= 60 -> CrimsonAlert
                item.stormSeverityScore >= 30 -> AmberWarn
                else -> EmeraldSafe
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = CockpitCard),
                border = BorderStroke(1.dp, CockpitBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Mi ${item.samplePoint.cumulativeMiles.roundToInt()} • ${item.localTimeFormatted} ${item.timeZoneAbbr}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Surface(
                            color = sevColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = "${item.stormSeverityScore}/100",
                                color = sevColor,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { (item.stormSeverityScore / 100f).coerceIn(0f, 1f) },
                        color = sevColor,
                        trackColor = CockpitBorder,
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                    )

                    item.weatherSlot?.let { slot ->
                        Text(
                            text = "${slot.tempF.roundToInt()}°F • Wind ${slot.windMph.roundToInt()} (gust ${slot.windGustMph.roundToInt()}) • Precip ${"%.2f".format(slot.precipInches)} in • Fuel ${item.fuelRemainingMiles.roundToInt()} mi",
                            style = MaterialTheme.typography.labelMedium,
                            color = SlateMuted,
                        )
                    }

                    item.metroStatus?.let { metro ->
                        val metroColor = if (metro.contains("Optimal")) EmeraldSafe else AmberWarn
                        Text(metro, color = metroColor, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }

                    if (item.hazardTags.isNotEmpty()) {
                        Text(item.hazardTags.joinToString(" • "), style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                    }
                }
            }
        }

        // 6. Quick Upcoming Rest Areas & Truck Stops
        if (intel.upcomingStops.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "UPCOMING STOPS (${intel.upcomingStops.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateMuted,
                )
            }
            items(intel.upcomingStops.take(12), key = { it.id }) { stop ->
                val ruleColor = when (stop.overnightRule.status) {
                    OvernightStatus.ALLOWED -> EmeraldSafe
                    OvernightStatus.TIME_LIMITED -> AmberWarn
                    OvernightStatus.PROHIBITED -> CrimsonAlert
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, CockpitBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stop.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${stop.distanceAheadMiles.roundToInt()} mi ahead • ${stop.overnightRule.stateCode} ${stop.overnightRule.status.name.replace('_', ' ')}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ruleColor,
                            )
                        }
                        FilledTonalButton(
                            onClick = { NavigationIntentHelper.openInGoogleMaps(context, stop.lat, stop.lon, stop.name) }
                        ) {
                            Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Nav")
                        }
                    }
                }
            }
        }
    }
}
