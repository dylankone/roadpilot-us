package com.roadpilot.us

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ScreenLockPortrait
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncDisabled
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roadpilot.us.BuildConfig
import com.roadpilot.us.ui.LayoutModeUtils
import com.roadpilot.us.ui.MainViewModel
import com.roadpilot.us.ui.screens.CockpitScreen
import com.roadpilot.us.ui.screens.CopilotScreen
import com.roadpilot.us.ui.screens.FoodScreen
import com.roadpilot.us.ui.screens.FuelScreen
import com.roadpilot.us.ui.screens.LiveScreen
import com.roadpilot.us.ui.screens.NavScreen
import com.roadpilot.us.ui.screens.ScannerAndSetupScreen
import com.roadpilot.us.ui.screens.StopsScreen
import com.roadpilot.us.ui.screens.TabletRightFeedPane
import com.roadpilot.us.ui.theme.CockpitBg
import com.roadpilot.us.ui.theme.CockpitBorder
import com.roadpilot.us.ui.theme.CockpitSurface
import com.roadpilot.us.ui.theme.CrimsonAlert
import com.roadpilot.us.ui.theme.CyanAccent
import com.roadpilot.us.ui.theme.EmeraldSafe
import com.roadpilot.us.ui.theme.RoadPilotTheme
import com.roadpilot.us.ui.theme.SlateMuted

private data class NavTab(val label: String, val icon: ImageVector)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RoadPilotTheme {
                RoadPilotApp(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoadPilotApp(viewModel: MainViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val configuration = LocalConfiguration.current
    val isTabletLandscape = LayoutModeUtils.isTabletLandscape(configuration.screenWidthDp, configuration.screenHeightDp)
    val scannerAndCobraEnabled = BuildConfig.ENABLE_SCANNER_AND_COBRA
    var selectedTab by remember(isTabletLandscape) { mutableIntStateOf(if (isTabletLandscape) 1 else 0) }
    val activity = context as? ComponentActivity

    DisposableEffect(state.keepScreenOn, state.continuousAutoSync, isTabletLandscape, activity) {
        val window = activity?.window
        if (window != null) {
            if (state.keepScreenOn && (state.continuousAutoSync || isTabletLandscape)) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val fine = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarse = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fine || coarse) {
            viewModel.startTrackingService()
        }
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (scannerAndCobraEnabled && Build.VERSION.SDK_INT >= 31) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.BLUETOOTH_SCAN)
                }
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                    add(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        } else {
            viewModel.startTrackingService()
        }
    }

    val setupTab = if (scannerAndCobraEnabled) {
        NavTab("Scanner", Icons.Default.Radio)
    } else {
        NavTab("Setup", Icons.Default.Settings)
    }
    val tabs = if (isTabletLandscape) {
        listOf(
            NavTab("Cockpit", Icons.Default.DirectionsCar),
            NavTab("Live", Icons.Default.Map),
            NavTab("Nav", Icons.Default.Navigation),
            NavTab("Stops", Icons.Default.LocalParking),
            NavTab("Fuel", Icons.Default.LocalGasStation),
            NavTab("Food", Icons.Default.Restaurant),
            NavTab("Co-Pilot", Icons.Default.Mic),
            setupTab,
        )
    } else {
        listOf(
            NavTab("Cockpit", Icons.Default.DirectionsCar),
            NavTab("Live", Icons.Default.Map),
            NavTab("Stops", Icons.Default.LocalParking),
            NavTab("Co-Pilot", Icons.Default.Mic),
            setupTab,
        )
    }

    val liveIdx = tabs.indexOfFirst { it.label == "Live" }.coerceAtLeast(0)
    val copilotIdx = tabs.indexOfFirst { it.label == "Co-Pilot" }.coerceAtLeast(0)
    val scannerIdx = tabs.indexOfFirst { it.label == "Scanner" || it.label == "Setup" }.coerceAtLeast(0)

    val renderActiveTab: @Composable (Boolean) -> Unit = { tabletMode ->
        when (tabs.getOrNull(selectedTab)?.label) {
            "Cockpit" -> CockpitScreen(
                state = state,
                onRefresh = { viewModel.refreshActiveMode() },
                onSpeakRecommendation = { text -> viewModel.speakIfVoiceEnabled(text) },
                onVoiceAsk = {
                    selectedTab = copilotIdx
                    viewModel.startVoiceCopilot()
                },
                onOpenTimeline = { selectedTab = liveIdx },
                onOpenRouteSetup = { selectedTab = scannerIdx },
                onClearRoute = { viewModel.clearRoute() },
                onToggleVoice = { viewModel.setVoiceEnabled(!state.autoSpeak) },
                onToggleKeepScreenOn = { viewModel.setKeepScreenOn(!state.keepScreenOn) },
                onToggleProactiveAlerts = { viewModel.setProactiveSpokenAlerts(!state.proactiveSpokenAlerts) },
                onToggleAvoidCameras = { viewModel.setAvoidCamerasMode(!state.avoidCamerasMode) },
                onResetFuelFull = { viewModel.resetFuelFull() },
                onResetDriveTimer = { viewModel.resetDriveTimer() },
                onDismissAutoAlert = { viewModel.dismissLastAutoAlert() },
                onToggleContinuousSync = { viewModel.setContinuousAutoSync(!state.continuousAutoSync) },
            )
            "Live" -> LiveScreen(
                state = state,
                timeline = viewModel.getSelectedScenarioTimeline(),
                onSelectScenario = { viewModel.selectScenario(it) },
                onRefresh = { viewModel.refreshActiveMode() },
                onToggleAvoidCameras = { viewModel.setAvoidCamerasMode(!state.avoidCamerasMode) },
                isTabletLandscape = tabletMode,
                onVoiceAsk = {
                    selectedTab = copilotIdx
                    viewModel.startVoiceCopilot()
                },
                onStartQuickNav = { dest -> viewModel.startQuickNavigation(dest) },
                onClearRoute = { viewModel.clearRoute() },
                onToggleNavVoice = { enabled -> viewModel.setNavVoiceGuidance(enabled) },
                onSpeakText = { txt -> viewModel.speakIfVoiceEnabled(txt) },
            )
            "Nav" -> NavScreen(
                state = state,
                onStartQuickNav = { dest -> viewModel.startQuickNavigation(dest) },
                onClearRoute = { viewModel.clearRoute() },
                onToggleNavVoice = { enabled -> viewModel.setNavVoiceGuidance(enabled) },
                onSpeakText = { txt -> viewModel.speakIfVoiceEnabled(txt) },
            )
            "Stops" -> StopsScreen(
                state = state,
                onSimulateStop = { stop, hours -> viewModel.simulateStopAt(stop, hours) },
                showFuelTabToggle = !tabletMode,
                onRefreshFuel = { viewModel.refreshNearbyFuelStations() },
                onResetFuelFull = { viewModel.resetFuelFull() },
                onRefreshStops = { viewModel.refreshRestStops() },
                onRefreshFood = { viewModel.refreshNearbyFoodPlaces() },
                onSpeakText = { txt -> viewModel.speakIfVoiceEnabled(txt) },
            )
            "Fuel" -> FuelScreen(
                state = state,
                onRefreshFuel = { viewModel.refreshNearbyFuelStations() },
                onResetFuelFull = { viewModel.resetFuelFull() },
            )
            "Food" -> FoodScreen(
                state = state,
                onRefreshFood = { viewModel.refreshNearbyFoodPlaces() },
                onSpeakText = { txt -> viewModel.speakIfVoiceEnabled(txt) },
            )
            "Co-Pilot" -> CopilotScreen(
                state = state,
                onSendQuery = { viewModel.sendCopilotQuery(it) },
                onVoiceAsk = { viewModel.startVoiceCopilot() },
                onStopVoice = { viewModel.voiceController.stopSpeaking() },
                onToggleAutoSpeak = { enabled -> viewModel.setVoiceEnabled(enabled) },
            )
            else -> ScannerAndSetupScreen(
                state = state,
                onRefreshScanners = { viewModel.refreshNearbyScanners() },
                onSelectScannerSystem = { viewModel.selectScannerSystem(it) },
                onPlayCall = { viewModel.playScannerCall(it) },
                onStopScanner = { viewModel.scannerPlayer.stop() },
                onScanCobra = { viewModel.scanForCobraRad480i() },
                onDisconnectCobra = { viewModel.disconnectCobra() },
                onRefreshBridgeStatus = { viewModel.refreshBridgeStatus() },
                onLaunchDriveSmarter = { viewModel.cobraBleMonitor.launchDriveSmarterApp() },
                onDropRadarPin = { band, msg -> viewModel.dropRadarReportPin(band, msg) },
                onPlanCustomTrip = { o, gps, d, hrs, fuel, range, mph ->
                    viewModel.planCustomTrip(o, gps, d, hrs, fuel, range, mph)
                    selectedTab = if (tabletMode) liveIdx else 0
                },
                onClearRoute = { viewModel.clearRoute() },
                onToggleSimulation = { viewModel.toggleSimulation(it) },
                onToggleCityRule = { viewModel.toggleCityRule(it) },
                onAddCityRule = { city, s, e, w, note -> viewModel.upsertCityRule(city, s, e, w, note) },
                onSaveGeminiSettings = { k, m, speak, mute ->
                    viewModel.updateGeminiSettings(k, m, speak, mute)
                },
                onToggleVoice = { viewModel.setVoiceEnabled(it) },
                onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
                onToggleProactiveAlerts = { viewModel.setProactiveSpokenAlerts(it) },
                onToggleAvoidCameras = { viewModel.setAvoidCamerasMode(it) },
                onSaveTomTomApiKey = { viewModel.updateTomTomApiKey(it) },
                onToggleContinuousSync = { viewModel.setContinuousAutoSync(it) },
            )
        }
    }

    if (isTabletLandscape) {
        Surface(
            color = CockpitBg,
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = CockpitSurface,
                    modifier = Modifier.width(84.dp),
                    header = {
                        Text(
                            text = "RP\nUS",
                            color = CyanAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        )
                    },
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, fontSize = 11.sp) },
                            )
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        IconButton(onClick = { viewModel.setVoiceEnabled(!state.autoSpeak) }) {
                            Icon(
                                imageVector = if (state.autoSpeak) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = "Toggle Voice Output",
                                tint = if (state.autoSpeak) CyanAccent else CrimsonAlert,
                            )
                        }
                        IconButton(onClick = { viewModel.setKeepScreenOn(!state.keepScreenOn) }) {
                            Icon(
                                imageVector = if (state.keepScreenOn) Icons.Default.Visibility else Icons.Default.ScreenLockPortrait,
                                contentDescription = "Toggle Dash Keep Screen On",
                                tint = if (state.keepScreenOn) EmeraldSafe else SlateMuted,
                            )
                        }
                        IconButton(onClick = { viewModel.setProactiveSpokenAlerts(!state.proactiveSpokenAlerts) }) {
                            Icon(
                                imageVector = if (state.proactiveSpokenAlerts) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                contentDescription = "Toggle Proactive Spoken Alerts",
                                tint = if (state.proactiveSpokenAlerts) CyanAccent else SlateMuted,
                            )
                        }
                    }
                }

                VerticalDivider(color = CockpitBorder)

                Box(
                    modifier = Modifier
                        .weight(0.55f)
                        .fillMaxHeight(),
                ) {
                    renderActiveTab(true)
                }

                VerticalDivider(color = CockpitBorder)

                TabletRightFeedPane(
                    state = state,
                    timeline = viewModel.getSelectedScenarioTimeline(),
                    onSelectScenario = { viewModel.selectScenario(it) },
                    onRefresh = { viewModel.refreshActiveMode() },
                    onClearRoute = { viewModel.clearRoute() },
                    onSpeakRecommendation = { text -> viewModel.speakIfVoiceEnabled(text) },
                    onResetFuelFull = { viewModel.resetFuelFull() },
                    onResetDriveTimer = { viewModel.resetDriveTimer() },
                    onToggleAvoidCameras = { viewModel.setAvoidCamerasMode(!state.avoidCamerasMode) },
                    modifier = Modifier
                        .weight(0.45f)
                        .fillMaxHeight(),
                )
            }
        }
    } else {
        Scaffold(
            containerColor = CockpitBg,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "RoadPilot US",
                            color = CyanAccent,
                        )
                    },
                    actions = {
                        Row {
                            IconButton(onClick = { viewModel.setContinuousAutoSync(!state.continuousAutoSync) }) {
                                Icon(
                                    imageVector = if (state.continuousAutoSync) Icons.Default.Sync else Icons.Default.SyncDisabled,
                                    contentDescription = "Toggle Road Trip Auto-Sync & GPS",
                                    tint = if (state.continuousAutoSync) EmeraldSafe else SlateMuted,
                                )
                            }
                            IconButton(onClick = { viewModel.setVoiceEnabled(!state.autoSpeak) }) {
                                Icon(
                                    imageVector = if (state.autoSpeak) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                    contentDescription = "Toggle Voice Output",
                                    tint = if (state.autoSpeak) CyanAccent else CrimsonAlert,
                                )
                            }
                            IconButton(onClick = { viewModel.setKeepScreenOn(!state.keepScreenOn) }) {
                                Icon(
                                    imageVector = if (state.keepScreenOn) Icons.Default.Visibility else Icons.Default.ScreenLockPortrait,
                                    contentDescription = "Toggle Dash Keep Screen On",
                                    tint = if (state.keepScreenOn) EmeraldSafe else SlateMuted,
                                )
                            }
                            IconButton(onClick = { viewModel.setProactiveSpokenAlerts(!state.proactiveSpokenAlerts) }) {
                                Icon(
                                    imageVector = if (state.proactiveSpokenAlerts) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                                    contentDescription = "Toggle Proactive Spoken Alerts",
                                    tint = if (state.proactiveSpokenAlerts) CyanAccent else SlateMuted,
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = CockpitSurface),
                )
            },
            bottomBar = {
                NavigationBar(containerColor = CockpitSurface) {
                    tabs.forEachIndexed { idx, tab ->
                        NavigationBarItem(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(modifier = Modifier.padding(padding)) {
                renderActiveTab(false)
            }
        }
    }
}
