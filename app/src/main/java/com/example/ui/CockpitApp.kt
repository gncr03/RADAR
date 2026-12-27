package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.CockpitTab
import com.example.model.CockpitUiState
import com.example.model.DrivingMode
import com.example.ui.components.VoiceCommandOverlay
import com.example.ui.screens.CockpitHomeScreen
import com.example.ui.screens.NavigationScreen
import com.example.ui.screens.RadarAlertsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CockpitTheme
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily
import com.example.viewmodel.CockpitViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CockpitApp(
    viewModel: CockpitViewModel,
    isDarkActive: Boolean,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (state.selectedTab != CockpitTab.COCKPIT && !state.voiceOverlayVisible) {
        BackHandler { viewModel.selectTab(CockpitTab.COCKPIT) }
    }
    if (state.voiceOverlayVisible) {
        BackHandler { viewModel.closeVoiceOverlay() }
    }

    var clockText by remember { mutableStateOf(currentClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = currentClock()
            delay(15_000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideHeadUnit = maxWidth >= 700.dp

            if (isWideHeadUnit) {
                WideHeadUnitLayout(
                    state = state,
                    clockText = clockText,
                    isDarkActive = isDarkActive,
                    viewModel = viewModel,
                )
            } else {
                CompactPhoneLayout(
                    state = state,
                    clockText = clockText,
                    isDarkActive = isDarkActive,
                    viewModel = viewModel,
                )
            }
        }

        // Transient Toast Banner
        AnimatedVisibility(
            visible = state.lastToastMessage != null && !state.voiceOverlayVisible,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 64.dp, start = 20.dp, end = 20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                shadowElevation = 10.dp,
            ) {
                Text(
                    text = state.lastToastMessage.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }

        // Hands-free Voice Command Overlay
        VoiceCommandOverlay(
            visible = state.voiceOverlayVisible,
            voiceState = state.voiceState,
            rmsDb = state.voiceRmsDb,
            onStartListening = { viewModel.triggerVoiceListening() },
            onRunQuickCommand = { cmd -> viewModel.processVoiceCommand(cmd) },
            onDismiss = { viewModel.closeVoiceOverlay() },
        )
    }
}

@Composable
private fun CompactPhoneLayout(
    state: CockpitUiState,
    clockText: String,
    isDarkActive: Boolean,
    viewModel: CockpitViewModel,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopTelemetryStrip(
            state = state,
            clockText = clockText,
            isDarkActive = isDarkActive,
            onToggleTheme = { viewModel.toggleThemeMode() },
            onModeTap = { viewModel.selectTab(CockpitTab.SETTINGS) },
            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = state.selectedTab,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "tab_content",
            ) { tab ->
                when (tab) {
                    CockpitTab.COCKPIT -> CockpitHomeScreen(
                        state = state,
                        onToggleCameraMode = { viewModel.toggleCameraMode() },
                        onReportRadar = { viewModel.reportMobileRadar() },
                        onAdjustSimSpeed = { viewModel.adjustSimSpeed(it) },
                        onSetSimSpeed = { viewModel.setSimSpeed(it) },
                        onOpenTurkeyMap = { viewModel.selectTab(CockpitTab.NAVIGATION) },
                    )
                    CockpitTab.NAVIGATION -> NavigationScreen(
                        state = state,
                        onSearchAndRouteNearest = { viewModel.searchAndRouteNearest(it) },
                        onSelectGeocodedPlace = { viewModel.routeToGeocodedPlace(it) },
                        onClearSearchResults = { viewModel.clearSearchResults() },
                        onSelectDestination = { viewModel.selectDestination(it) },
                        onSelectRoute = { viewModel.selectRouteAlternative(it) },
                        onFocusTurkey = { viewModel.focusTurkeyOverview() },
                        onRecenterVehicle = { viewModel.recenterOnVehicle() },
                        onGoToCockpit3D = { viewModel.selectTab(CockpitTab.COCKPIT) },
                    )
                    CockpitTab.RADAR -> RadarAlertsScreen(
                        state = state,
                        onReportRadar = { viewModel.reportMobileRadar() },
                        onRemoveUserRadar = { viewModel.removeUserRadar(it) },
                        onUpdateSettings = { viewModel.updateSettings(it) },
                    )
                    CockpitTab.SETTINGS -> SettingsScreen(
                        state = state,
                        onSetDrivingMode = { viewModel.setDrivingMode(it) },
                        onUpdateSettings = { viewModel.updateSettings(it) },
                        onCheckUpdates = { viewModel.checkForUpdates(it) },
                    )
                }
            }
        }

        CockpitBottomBar(
            selectedTab = state.selectedTab,
            onSelectTab = { viewModel.selectTab(it) },
            onVoiceClick = { viewModel.openVoiceOverlay(autoStartListening = false) },
        )
    }
}

@Composable
private fun WideHeadUnitLayout(
    state: CockpitUiState,
    clockText: String,
    isDarkActive: Boolean,
    viewModel: CockpitViewModel,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        // Left Automotive Navigation Rail
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .width(86.dp)
                .fillMaxHeight(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.padding(vertical = 12.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CockpitTab.entries.forEach { tab ->
                        val selected = state.selectedTab == tab
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .size(62.dp)
                                .testTag("rail_tab_${tab.name.lowercase()}")
                                .clickable { viewModel.selectTab(tab) },
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = tabIcon(tab),
                                    contentDescription = tab.label,
                                    tint = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(26.dp),
                                )
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                VoiceMicOrbButton(
                    onClick = { viewModel.openVoiceOverlay(autoStartListening = false) },
                    sizeDp = 62.dp,
                )
            }
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            TopTelemetryStrip(
                state = state,
                clockText = clockText,
                isDarkActive = isDarkActive,
                onToggleTheme = { viewModel.toggleThemeMode() },
                onModeTap = { viewModel.selectTab(CockpitTab.SETTINGS) },
            )

            // Persistent Widescreen Split: 3D Cockpit + Live Interactive Turkey Map!
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Box(modifier = Modifier.weight(1.1f).fillMaxHeight()) {
                    CockpitHomeScreen(
                        state = state,
                        onToggleCameraMode = { viewModel.toggleCameraMode() },
                        onReportRadar = { viewModel.reportMobileRadar() },
                        onAdjustSimSpeed = { viewModel.adjustSimSpeed(it) },
                        onSetSimSpeed = { viewModel.setSimSpeed(it) },
                        onOpenTurkeyMap = { viewModel.selectTab(CockpitTab.NAVIGATION) },
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.weight(1.05f).fillMaxHeight(),
                ) {
                    when (state.selectedTab) {
                        CockpitTab.COCKPIT, CockpitTab.NAVIGATION -> NavigationScreen(
                            state = state,
                            onSearchAndRouteNearest = { viewModel.searchAndRouteNearest(it) },
                            onSelectGeocodedPlace = { viewModel.routeToGeocodedPlace(it) },
                            onClearSearchResults = { viewModel.clearSearchResults() },
                            onSelectDestination = { viewModel.selectDestination(it) },
                            onSelectRoute = { viewModel.selectRouteAlternative(it) },
                            onFocusTurkey = { viewModel.focusTurkeyOverview() },
                            onRecenterVehicle = { viewModel.recenterOnVehicle() },
                            onGoToCockpit3D = { viewModel.selectTab(CockpitTab.COCKPIT) },
                        )
                        CockpitTab.RADAR -> RadarAlertsScreen(
                            state = state,
                            onReportRadar = { viewModel.reportMobileRadar() },
                            onRemoveUserRadar = { viewModel.removeUserRadar(it) },
                            onUpdateSettings = { viewModel.updateSettings(it) },
                        )
                        CockpitTab.SETTINGS -> SettingsScreen(
                            state = state,
                            onSetDrivingMode = { viewModel.setDrivingMode(it) },
                            onUpdateSettings = { viewModel.updateSettings(it) },
                            onCheckUpdates = { viewModel.checkForUpdates(it) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopTelemetryStrip(
    state: CockpitUiState,
    clockText: String,
    isDarkActive: Boolean,
    onToggleTheme: () -> Unit,
    onModeTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = CockpitTheme.palette
    val isLiveGps = state.drivingMode == DrivingMode.LIVE_GPS

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "VeloDrive TR",
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Surface(
                    shape = CircleShape,
                    color = if (isLiveGps) palette.safeContainer else palette.cautionContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isLiveGps) palette.safeAccent else palette.cautionAccent,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(32.dp)
                        .testTag("mode_status_pill")
                        .clickable(onClick = onModeTap),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp),
                    ) {
                        Icon(
                            imageVector = if (isLiveGps) Icons.Rounded.GpsFixed else Icons.Rounded.Science,
                            contentDescription = null,
                            tint = if (isLiveGps) palette.safeAccent else palette.cautionAccent,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (isLiveGps) "CANLI GPS" else "SİMÜLASYON",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isLiveGps) palette.safeAccent else palette.cautionAccent,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = clockText,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("theme_toggle_button"),
                ) {
                    Icon(
                        imageVector = if (isDarkActive) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Koyu ve açık tema değiştir",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CockpitBottomBar(
    selectedTab: CockpitTab,
    onSelectTab: (CockpitTab) -> Unit,
    onVoiceClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        shadowElevation = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .padding(horizontal = 6.dp),
        ) {
            BottomNavItem(CockpitTab.COCKPIT, selectedTab == CockpitTab.COCKPIT) {
                onSelectTab(CockpitTab.COCKPIT)
            }
            BottomNavItem(CockpitTab.NAVIGATION, selectedTab == CockpitTab.NAVIGATION) {
                onSelectTab(CockpitTab.NAVIGATION)
            }

            VoiceMicOrbButton(
                onClick = onVoiceClick,
                sizeDp = 62.dp,
            )

            BottomNavItem(CockpitTab.RADAR, selectedTab == CockpitTab.RADAR) {
                onSelectTab(CockpitTab.RADAR)
            }
            BottomNavItem(CockpitTab.SETTINGS, selectedTab == CockpitTab.SETTINGS) {
                onSelectTab(CockpitTab.SETTINGS)
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    tab: CockpitTab,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .size(width = 64.dp, height = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) activeColor.copy(alpha = 0.14f) else Color.Transparent)
            .testTag("bottom_tab_${tab.name.lowercase()}")
            .clickable(onClick = onClick),
    ) {
        Icon(
            imageVector = tabIcon(tab),
            contentDescription = tab.label,
            tint = if (selected) activeColor else inactiveColor,
            modifier = Modifier.size(26.dp),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) activeColor else inactiveColor,
        )
    }
}

@Composable
private fun VoiceMicOrbButton(
    onClick: () -> Unit,
    sizeDp: Dp,
) {
    val palette = CockpitTheme.palette
    Surface(
        shape = CircleShape,
        color = Color.Transparent,
        modifier = Modifier
            .size(sizeDp)
            .shadow(
                elevation = 14.dp,
                shape = CircleShape,
                ambientColor = palette.navRibbon,
                spotColor = palette.navRibbon,
            )
            .testTag("voice_fab_button")
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary,
                            palette.navRibbon.copy(alpha = 0.78f),
                        ),
                    ),
                ),
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "Sesli komut başlat",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

private fun tabIcon(tab: CockpitTab): ImageVector = when (tab) {
    CockpitTab.COCKPIT -> Icons.Rounded.DirectionsCar
    CockpitTab.NAVIGATION -> Icons.Rounded.Map
    CockpitTab.RADAR -> Icons.Rounded.Radar
    CockpitTab.SETTINGS -> Icons.Rounded.Settings
}

private fun currentClock(): String =
    SimpleDateFormat("HH:mm", Locale.forLanguageTag("tr")).format(Date())
