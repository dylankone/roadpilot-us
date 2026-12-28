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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.roadpilot.us.BuildConfig
import com.roadpilot.us.domain.model.ScannerCall
import com.roadpilot.us.domain.model.ScannerSystem
import com.roadpilot.us.radar.DriveSmarterBridgeService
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
fun ScannerAndSetupScreen(
    state: RoadPilotUiState,
    onRefreshScanners: () -> Unit,
    onSelectScannerSystem: (ScannerSystem) -> Unit,
    onPlayCall: (ScannerCall) -> Unit,
    onStopScanner: () -> Unit,
    onScanCobra: () -> Unit,
    onDisconnectCobra: () -> Unit,
    onRefreshBridgeStatus: () -> Unit,
    onLaunchDriveSmarter: () -> Boolean,
    onDropRadarPin: (String, String) -> Unit,
    onPlanCustomTrip: (String, Boolean, String, Int, Double, Double, Int) -> Unit,
    onClearRoute: () -> Unit,
    onToggleSimulation: (Boolean) -> Unit,
    onToggleCityRule: (String) -> Unit,
    onAddCityRule: (String, Int, Int, Boolean, String) -> Unit,
    onSaveGeminiSettings: (String, String, Boolean, Boolean) -> Unit,
    onToggleVoice: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleProactiveAlerts: (Boolean) -> Unit,
    onToggleAvoidCameras: (Boolean) -> Unit,
    onSaveTomTomApiKey: (String) -> Unit,
    showScannerAndCobra: Boolean = BuildConfig.ENABLE_SCANNER_AND_COBRA,
    onToggleContinuousSync: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()

    var originText by remember(state.config.originLabel) { mutableStateOf(state.config.originLabel) }
    var useGpsOrigin by remember { mutableStateOf(false) }
    var destText by remember(state.config.destinationLabel) { mutableStateOf(state.config.destinationLabel) }
    var deadlineHoursText by remember { mutableStateOf("16") }
    var fuelPercentText by remember(state.config.currentFuelPercent) { mutableStateOf(state.config.currentFuelPercent.roundToInt().toString()) }
    var rangeMilesText by remember(state.config.vehicleRangeMiles) { mutableStateOf(state.config.vehicleRangeMiles.roundToInt().toString()) }
    var cruiseMphText by remember(state.config.preferredCruiseMph) { mutableStateOf(state.config.preferredCruiseMph.toString()) }

    var newCityName by remember { mutableStateOf("") }
    var newCityStart by remember { mutableStateOf("0") }
    var newCityEnd by remember { mutableStateOf("4") }
    var newCityWinter by remember { mutableStateOf(true) }

    var apiKeyInput by remember(state.geminiApiKey) { mutableStateOf(state.geminiApiKey) }
    var selectedModel by remember(state.geminiModel) { mutableStateOf(state.geminiModel) }
    var tomTomKeyInput by remember(state.tomTomApiKey) { mutableStateOf(state.tomTomApiKey) }

    LaunchedEffect(showScannerAndCobra) {
        if (showScannerAndCobra) {
            onRefreshBridgeStatus()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (showScannerAndCobra) {
            // 0. COBRA RAD 480i & DRIVE SMARTER BRIDGE CARD
            Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, if (state.cobraStatus.isConnected || state.cobraStatus.bridgeEnabled) EmeraldSafe else CockpitBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Radar, contentDescription = null, tint = Color(0xFFFF5722))
                        Spacer(Modifier.width(8.dp))
                        Text("COBRA RAD 480i & DRIVE SMARTER", style = MaterialTheme.typography.titleMedium)
                    }
                    Surface(
                        color = (if (state.cobraStatus.bridgeEnabled) EmeraldSafe else AmberWarn).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = if (state.cobraStatus.bridgeEnabled) "BRIDGE ON" else "BRIDGE OFF",
                            color = if (state.cobraStatus.bridgeEnabled) EmeraldSafe else AmberWarn,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                Text(
                    state.cobraStatus.statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                )
                Text(
                    "Keep Drive Smarter paired to your RAD 480i over Bluetooth and enable the Drive Smarter Bridge so every Ka/K/Laser/Police alert automatically plots live on your RoadPilot map.",
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateMuted,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { DriveSmarterBridgeService.openNotificationAccessSettings(context) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (state.cobraStatus.bridgeEnabled) "Bridge Settings" else "Enable Drive Smarter Bridge")
                    }
                    FilledTonalButton(
                        onClick = { onLaunchDriveSmarter() },
                    ) {
                        Text("Open Drive Smarter")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = if (state.cobraStatus.isConnected) onDisconnectCobra else onScanCobra,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.BluetoothSearching, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when {
                                state.cobraStatus.isConnected -> "Disconnect BLE"
                                state.cobraStatus.isScanning -> "Scanning..."
                                else -> "Scan Cobra BLE"
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = { onDropRadarPin("Police / Radar Spot", "Spotted near truck") },
                    ) {
                        Text("+ Drop Radar Pin")
                    }
                }

                if (state.radarAlerts.isNotEmpty()) {
                    Text("RECENT DETECTOR REPORTS (${state.radarAlerts.size})", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFF5722))
                    state.radarAlerts.take(4).forEach { r ->
                        Text("• ${r.bandOrType} (${r.source}): ${r.message}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // 1. POLICE / FIRE / DOT SCANNER CARD
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, CockpitBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Radio, contentDescription = null, tint = CyanAccent)
                        Spacer(Modifier.width(8.dp))
                        Text("NEARBY POLICE / FIRE / DOT SCANNER", style = MaterialTheme.typography.titleMedium)
                    }
                    FilledTonalButton(onClick = onRefreshScanners) {
                        Text("Scan Area")
                    }
                }

                state.intelligence?.scannerLawWarning?.let { law ->
                    Text(law, color = CrimsonAlert, style = MaterialTheme.typography.bodyMedium)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-mute in restricted states (IN/KY/MN/NY/FL)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(
                        checked = state.autoMuteRestrictedScanner,
                        onCheckedChange = { onSaveGeminiSettings(apiKeyInput, selectedModel, state.autoSpeak, it) },
                    )
                }

                if (state.scannerSystems.isNotEmpty()) {
                    Text("OpenMHz Trunked Systems within 85 mi:", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.scannerSystems.take(3).forEach { sys ->
                            FilterChip(
                                selected = sys.shortName == state.selectedScannerSystem?.shortName,
                                onClick = { onSelectScannerSystem(sys) },
                                label = { Text("${sys.city.ifBlank { sys.shortName }} (${sys.distanceMiles.roundToInt()}m)") },
                            )
                        }
                    }
                } else {
                    Text(
                        "Tap 'Scan Area' to discover nearby OpenMHz public-safety radio systems for your current GPS position.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted,
                    )
                }

                if (state.scannerPlaying && state.currentScannerCall != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Playing: ${state.currentScannerCall.talkgroupTag} — ${state.currentScannerCall.description}",
                            color = EmeraldSafe,
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = onStopScanner) {
                            Icon(Icons.Default.Stop, contentDescription = "Stop")
                            Text("Stop")
                        }
                    }
                }

                state.scannerCalls.take(5).forEach { call ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${call.talkgroupTag} • ${call.durationSec}s", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(call.description, style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                        }
                        FilledTonalButton(onClick = { onPlayCall(call) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Play")
                            Text("Listen")
                        }
                    }
                }

                state.scannerLocation?.broadcastifyUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Open County Broadcastify Directory (${state.scannerLocation.city}, ${state.scannerLocation.stateCode})")
                    }
                }
            }
        }
        }

        // 2. TRIP ROUTE & SIMULATION SETUP
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, CockpitBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TRIP ROUTE & SIMULATION", style = MaterialTheme.typography.titleMedium, color = CyanAccent)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Simulate Driving Along Route (Test Mode)", style = MaterialTheme.typography.bodyMedium, color = AmberWarn)
                    Switch(checked = state.simulationRunning, onCheckedChange = onToggleSimulation)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Use Current GPS as Origin", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = useGpsOrigin, onCheckedChange = { useGpsOrigin = it })
                }

                if (!useGpsOrigin) {
                    OutlinedTextField(
                        value = originText,
                        onValueChange = { originText = it },
                        label = { Text("Origin City / State") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }

                OutlinedTextField(
                    value = destText,
                    onValueChange = { destText = it },
                    label = { Text("Destination City / State") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = deadlineHoursText,
                        onValueChange = { deadlineHoursText = it },
                        label = { Text("Deadline (hrs)") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = cruiseMphText,
                        onValueChange = { cruiseMphText = it },
                        label = { Text("Cruise mph") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fuelPercentText,
                        onValueChange = { fuelPercentText = it },
                        label = { Text("Fuel %") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = rangeMilesText,
                        onValueChange = { rangeMilesText = it },
                        label = { Text("Tank Range mi") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Avoid Flock / Surveillance Cameras", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = state.avoidCamerasMode, onCheckedChange = onToggleAvoidCameras)
                }

                Button(
                    onClick = {
                        onPlanCustomTrip(
                            originText,
                            useGpsOrigin,
                            destText,
                            deadlineHoursText.toIntOrNull() ?: 14,
                            fuelPercentText.toDoubleOrNull() ?: 75.0,
                            rangeMilesText.toDoubleOrNull() ?: 420.0,
                            cruiseMphText.toIntOrNull() ?: 70,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Build Route & Run Time-Shifted Forecast")
                }

                if (state.hasActiveRoute) {
                    OutlinedButton(
                        onClick = onClearRoute,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Remove Route (Run Free-Drive Mode)")
                    }
                }
            }
        }

        // 3. CITY TIMING WINDOWS (e.g. Chicago 12 AM - 4 AM Winter)
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, CockpitBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CITY TIMING & SEASONAL WINDOWS", style = MaterialTheme.typography.titleMedium, color = CyanAccent)
                state.cityRules.take(6).forEach { rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${rule.cityName} (${rule.preferredStartHour}:00–${rule.preferredEndHour}:00${if (rule.winterOnly) " • Winter" else ""})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(rule.note, style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                        }
                        Switch(checked = rule.enabled, onCheckedChange = { onToggleCityRule(rule.id) })
                    }
                }

                Text("Add / Override City Window", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newCityName,
                        onValueChange = { newCityName = it },
                        label = { Text("City") },
                        modifier = Modifier.weight(1.5f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = newCityStart,
                        onValueChange = { newCityStart = it },
                        label = { Text("Start hr") },
                        modifier = Modifier.weight(0.75f),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = newCityEnd,
                        onValueChange = { newCityEnd = it },
                        label = { Text("End hr") },
                        modifier = Modifier.weight(0.75f),
                        singleLine = true,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Winter Only (Nov–Mar)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = newCityWinter, onCheckedChange = { newCityWinter = it })
                }
                FilledTonalButton(
                    onClick = {
                        if (newCityName.isNotBlank()) {
                            onAddCityRule(
                                newCityName.trim(),
                                newCityStart.toIntOrNull() ?: 0,
                                newCityEnd.toIntOrNull() ?: 4,
                                newCityWinter,
                                "Custom driver preference",
                            )
                            newCityName = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save City Window")
                }
            }
        }

        // 4. GEMINI API KEY & MODEL SETTINGS
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, CockpitBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("GEMINI VOICE CO-PILOT SETTINGS", style = MaterialTheme.typography.titleMedium, color = CyanAccent)
                Text(
                    "Stored locally on your Pixel 10 XL. Leave blank to use the free offline co-pilot engine.",
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateMuted,
                )
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("Gemini API Key (AIza...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite").forEach { modelId ->
                        FilterChip(
                            selected = selectedModel == modelId,
                            onClick = { selectedModel = modelId },
                            label = { Text(modelId) },
                        )
                    }
                }
                Button(
                    onClick = {
                        onSaveGeminiSettings(apiKeyInput, selectedModel, state.autoSpeak, state.autoMuteRestrictedScanner)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save AI Settings")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Voice Output (TTS)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = state.autoSpeak, onCheckedChange = onToggleVoice)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Keep Screen On (Dash Mount Mode)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = state.keepScreenOn, onCheckedChange = onToggleKeepScreenOn)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Proactive Spoken Storm & Stop Alerts", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = state.proactiveSpokenAlerts, onCheckedChange = onToggleProactiveAlerts)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Road Trip Auto-Sync & Live GPS (Turn OFF for 0% standby battery)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = state.continuousAutoSync, onCheckedChange = onToggleContinuousSync)
                }

                Spacer(Modifier.height(6.dp))
                Text("OPTIONAL TOMTOM TRAFFIC KEY (50-STATE CLOSURES)", style = MaterialTheme.typography.labelMedium, color = CyanAccent)
                Text(
                    "USDOT WZDx feeds work free without a key. Add a free TomTom Traffic API key for extra 50-state crash/closure coverage.",
                    style = MaterialTheme.typography.labelMedium,
                    color = SlateMuted,
                )
                OutlinedTextField(
                    value = tomTomKeyInput,
                    onValueChange = { tomTomKeyInput = it },
                    label = { Text("TomTom API Key (optional)") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                FilledTonalButton(
                    onClick = { onSaveTomTomApiKey(tomTomKeyInput) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Save Traffic Key")
                }
            }
        }
    }
}
