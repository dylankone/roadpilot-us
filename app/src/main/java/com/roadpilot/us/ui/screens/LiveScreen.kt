package com.roadpilot.us.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.roadpilot.us.data.static.UsRoadKnowledge
import com.roadpilot.us.domain.model.ScenarioType
import com.roadpilot.us.domain.model.TimelinePointEvaluation
import com.roadpilot.us.domain.util.GeoUtils
import com.roadpilot.us.ui.LiveMapPayloadBuilder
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
fun LiveScreen(
    state: RoadPilotUiState,
    timeline: List<TimelinePointEvaluation>,
    onSelectScenario: (String) -> Unit,
    onRefresh: () -> Unit,
    onToggleAvoidCameras: () -> Unit,
    isTabletLandscape: Boolean = false,
    onVoiceAsk: (() -> Unit)? = null,
    onStartQuickNav: (String) -> Unit = {},
    onClearRoute: () -> Unit = {},
    onToggleNavVoice: (Boolean) -> Unit = {},
    onSpeakText: (String) -> Unit = {},
) {
    var modeIndex by remember { mutableIntStateOf(0) } // 0 = Radar Map, 1 = Turn-by-Turn, 2 = Checkpoints

    Column(modifier = Modifier.fillMaxSize()) {
        // Sub-view Switcher: Radar Map vs Turn-by-Turn vs Checkpoints (shown in portrait; in tablet mode Nav has a rail tab and right pane lists checkpoints)
        if (!isTabletLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = modeIndex == 0,
                    onClick = { modeIndex = 0 },
                    label = { Text("Radar Map") },
                )
                FilterChip(
                    selected = modeIndex == 1,
                    onClick = { modeIndex = 1 },
                    label = { Text("Turn-by-Turn") },
                )
                FilterChip(
                    selected = modeIndex == 2,
                    onClick = { modeIndex = 2 },
                    label = { Text("Checkpoints") },
                )
                FilledTonalButton(onClick = onRefresh, enabled = !state.isRefreshingTrip) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sync")
                }
            }
        }

        when {
            !isTabletLandscape && modeIndex == 1 -> {
                NavScreen(
                    state = state,
                    onStartQuickNav = onStartQuickNav,
                    onClearRoute = onClearRoute,
                    onToggleNavVoice = onToggleNavVoice,
                    onSpeakText = onSpeakText,
                )
            }
            !isTabletLandscape && modeIndex == 2 -> {
                TimelineScreen(
                    state = state,
                    timeline = timeline,
                    onSelectScenario = onSelectScenario,
                )
            }
            else -> {
                LiveRadarMapView(
                    state = state,
                    timeline = timeline,
                    onSelectScenario = onSelectScenario,
                    onToggleAvoidCameras = onToggleAvoidCameras,
                    isTabletLandscape = isTabletLandscape,
                    onVoiceAsk = onVoiceAsk,
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun LiveRadarMapView(
    state: RoadPilotUiState,
    timeline: List<TimelinePointEvaluation>,
    onSelectScenario: (String) -> Unit,
    onToggleAvoidCameras: () -> Unit,
    isTabletLandscape: Boolean = false,
    onVoiceAsk: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val intel = state.intelligence
    val activeId = if (intel != null) (state.selectedScenarioId ?: intel.topRecommendation.id) else null
    val selectedScenario = if (intel != null) (intel.scenarios.firstOrNull { it.id == activeId } ?: intel.topRecommendation) else null

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageReady by remember { mutableStateOf(false) }
    var radarPlaying by remember { mutableStateOf(false) }
    var radarVisible by remember { mutableStateOf(true) }
    var radarSource by remember { mutableStateOf("nexrad") }

    val payloadJsonString = remember(
        intel,
        timeline,
        selectedScenario,
        state.telemetry,
        state.incomingWeather,
        state.freeDriveStops,
        state.nearbyFuelStations,
        state.radarAlerts,
        state.surveillanceCameras,
        state.roadIncidents,
    ) {
        if (intel != null && selectedScenario != null) {
            LiveMapPayloadBuilder.buildPayloadJson(
                intel = intel,
                scenarioTimeline = timeline,
                selectedScenario = selectedScenario,
                radarAlerts = state.radarAlerts,
                fuelStations = state.nearbyFuelStations,
                cameras = state.surveillanceCameras,
                incidents = state.roadIncidents,
            ).toString()
        } else {
            LiveMapPayloadBuilder.buildFreeDrivePayloadJson(
                telemetry = state.telemetry,
                incoming = state.incomingWeather,
                stops = state.freeDriveStops,
                fuelStations = state.nearbyFuelStations,
                radarAlerts = state.radarAlerts,
                cameras = state.surveillanceCameras,
                incidents = state.roadIncidents,
            ).toString()
        }
    }

    LaunchedEffect(pageReady, payloadJsonString) {
        val wv = webViewRef
        if (pageReady && wv != null) {
            wv.evaluateJavascript("window.updateRoadPilotMap($payloadJsonString);", null)
        }
    }

    val scroll = rememberScrollState()
    val containerMod = if (isTabletLandscape) {
        Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    } else {
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 14.dp, vertical = 4.dp)
    }
    Column(
        modifier = containerMod,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Live Scenario Verification Bar (in portrait with route; tablet has it in the right feed pane)
        if (!isTabletLandscape && intel != null) {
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

        // Interactive Live Radar + Route Map WebView
        val mapCardMod = if (isTabletLandscape) {
            Modifier
                .fillMaxWidth()
                .weight(1f)
        } else {
            Modifier
                .fillMaxWidth()
                .height(330.dp)
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = CockpitCard),
            border = BorderStroke(1.dp, CockpitBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = mapCardMod,
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp)),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(0xFF0A0F1A.toInt())
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        setOnTouchListener { v, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                            false
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                                Log.d("RoadPilotMap", "${msg.message()} (${msg.lineNumber()})")
                                return true
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                pageReady = true
                            }
                        }
                        val html = ctx.assets.open("live_radar_map.html").bufferedReader().use { it.readText() }
                        loadDataWithBaseURL("https://roadpilot.us/", html, "text/html", "UTF-8", null)
                        webViewRef = this
                    }
                },
            )
        }

        // Map & Radar Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(onClick = {
                radarPlaying = !radarPlaying
                webViewRef?.evaluateJavascript("window.toggleRadarPlay();", null)
            }) {
                Icon(if (radarPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (radarPlaying) "Pause" else "Animate")
            }
            FilterChip(
                selected = radarVisible,
                onClick = {
                    radarVisible = !radarVisible
                    if (!radarVisible) radarPlaying = false
                    webViewRef?.evaluateJavascript("window.setRadarVisible($radarVisible);", null)
                },
                leadingIcon = { Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (radarVisible) "Radar ON" else "Radar OFF") },
            )
            FilterChip(
                selected = radarSource == "nexrad",
                onClick = {
                    radarSource = if (radarSource == "nexrad") "rainviewer" else "nexrad"
                    radarPlaying = false
                    radarVisible = true
                    webViewRef?.evaluateJavascript("window.switchRadarSource('$radarSource');", null)
                },
                label = { Text(if (radarSource == "nexrad") "NOAA NEXRAD" else "RainViewer") },
            )
            FilledTonalButton(onClick = {
                radarPlaying = false
                radarVisible = true
                webViewRef?.evaluateJavascript("window.stepRadar(-1);", null)
            }) {
                Text("-5m")
            }
            FilledTonalButton(onClick = {
                radarPlaying = false
                radarVisible = true
                webViewRef?.evaluateJavascript("window.stepRadar(1);", null)
            }) {
                Text("+5m")
            }
            FilledTonalButton(onClick = {
                webViewRef?.evaluateJavascript("window.recenterGps();", null)
            }) {
                Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("GPS")
            }
            FilledTonalButton(onClick = {
                webViewRef?.evaluateJavascript("window.fitRoute();", null)
            }) {
                Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Fit Route")
            }
            FilterChip(
                selected = state.avoidCamerasMode,
                onClick = onToggleAvoidCameras,
                label = { Text(if (state.avoidCamerasMode) "Avoid Cams: ON" else "Avoid Cams") },
            )
            val dotState = state.scannerLocation?.stateCode?.ifBlank { null }
                ?: UsRoadKnowledge.stateBoundsEstimate(state.telemetry.lat, state.telemetry.lon)
            val (_, dotUrl) = UsRoadKnowledge.dotTrafficCamPortal(dotState)
            FilledTonalButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dotUrl))) }
            }) {
                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("$dotState DOT Cams")
            }
        }

        if (isTabletLandscape) {
            onVoiceAsk?.let { ask ->
                Button(
                    onClick = ask,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isListening) CrimsonAlert else CyanAccent,
                        contentColor = Color(0xFF041421),
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (state.isListening) "Listening... ${state.partialTranscript}".trim() else "PUSH TO TALK • ASK ROADPILOT",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            return
        }

        if (intel == null || selectedScenario == null) {
            // Free-Drive Portrait summary card
            state.incomingWeather?.let { inc ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CockpitCard),
                    border = BorderStroke(1.dp, CyanAccent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("FREE-DRIVE INCOMING WEATHER", style = MaterialTheme.typography.labelMedium, color = CyanAccent, fontWeight = FontWeight.Bold)
                        Text(inc.headline, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            return
        }

        // Pull-Off vs Continue Live Decision Card (portrait mode with route)
        val currentMile = GeoUtils.nearestRouteMile(intel.telemetry.lat, intel.telemetry.lon, intel.route.samplePoints)
        val nextCheckpoints = timeline
            .filter { it.samplePoint.cumulativeMiles >= currentMile - 5.0 }
            .take(3)
        val next3Peak = nextCheckpoints.maxOfOrNull { it.stormSeverityScore } ?: 0
        val shouldPullOff = (selectedScenario.type == ScenarioType.PULL_OVER_WAIT ||
            selectedScenario.type == ScenarioType.SLEEP_AT_STOP) && selectedScenario.stopTarget != null

        val verdictColor = when {
            shouldPullOff -> AmberWarn
            next3Peak >= 55 -> CrimsonAlert
            else -> EmeraldSafe
        }
        val verdictText = when {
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
                Surface(
                    color = verdictColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = verdictText,
                        color = verdictColor,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                Text(selectedScenario.headline, style = MaterialTheme.typography.titleMedium)

                val slackSign = if (selectedScenario.slackMinutes >= 0) "+" else "-"
                val slackHr = abs(selectedScenario.slackMinutes) / 60
                val slackMin = abs(selectedScenario.slackMinutes) % 60
                Text(
                    text = "Peak storm: ${selectedScenario.peakStormScore}/100 • Deadline buffer: $slackSign${slackHr}h ${slackMin}m",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                )

                selectedScenario.stopTarget?.let { stop ->
                    Text(
                        text = "Target Stop: ${stop.name} (${stop.distanceAheadMiles.roundToInt()} mi ahead) • ${stop.overnightRule.summary}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyanAccent,
                    )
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
                        Text("Navigate to Pull-Off Stop in Google Maps")
                    }
                }

                if (nextCheckpoints.isNotEmpty()) {
                    Text("NEXT CHECKPOINTS ON THIS OPTION", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                    nextCheckpoints.forEach { cp ->
                        val riskColor = when {
                            cp.stormSeverityScore >= 60 -> CrimsonAlert
                            cp.stormSeverityScore >= 30 -> AmberWarn
                            else -> EmeraldSafe
                        }
                        val temp = cp.weatherSlot?.tempF?.roundToInt()?.toString() ?: "?"
                        val gust = cp.weatherSlot?.windGustMph?.roundToInt()?.toString() ?: "?"
                        val extra = cp.metroStatus ?: cp.hazardTags.joinToString(", ").ifBlank { "Clear" }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Mi ${cp.samplePoint.cumulativeMiles.roundToInt()} • ${cp.localTimeFormatted} ${cp.timeZoneAbbr}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text("${temp}°F, gust ${gust}mph • $extra", style = MaterialTheme.typography.labelMedium, color = SlateMuted)
                            }
                            Text(
                                "${cp.stormSeverityScore}/100",
                                color = riskColor,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
