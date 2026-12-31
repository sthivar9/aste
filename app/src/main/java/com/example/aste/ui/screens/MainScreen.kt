package com.example.aste.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.navigation.BottomNavItem
import com.example.aste.ui.components.AppNavigationBar
import com.example.aste.ui.components.FloatingChromePalette
import com.example.aste.ui.components.FloatingGlassMenu
import com.example.aste.ui.components.FloatingGlassMenuDivider
import com.example.aste.ui.components.rememberFloatingChromePalette
import com.example.aste.ui.screens.history.HistoryScreen
import com.example.aste.ui.screens.history.TripAnalyticsScreen
import com.example.aste.ui.screens.home.HomeScreen
import com.example.aste.ui.screens.profile.ProfileScreen
import com.example.aste.ui.theme.AsteTheme
import com.example.aste.ui.theme.findActivity
import com.example.aste.ui.viewmodel.LocationViewModel
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

@OptIn(ExperimentalHazeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel(),
    onLightThemeChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val trackingSettings by viewModel.trackingSettingsState.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var selectedItemName by rememberSaveable { mutableStateOf(BottomNavItem.HOME.name) }
    val selectedItem = remember(selectedItemName) {
        BottomNavItem.entries.firstOrNull { it.name == selectedItemName } ?: BottomNavItem.HOME
    }
    var selectedAnalyticsSessionId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedAnalyticsSession = remember(selectedAnalyticsSessionId, sessions) {
        selectedAnalyticsSessionId?.let { id -> sessions.firstOrNull { it.id == id } }
    }
    var isTrackingSettingsOpen by remember { mutableStateOf(false) }
    var selectedTransportMode by rememberSaveable { mutableIntStateOf(0) } // 0: Walk, 1: Bike, 2: Car
    var isHomeLightMap by rememberSaveable { mutableStateOf(false) }
    var homeMapStyleUri by rememberSaveable { mutableStateOf(com.mapbox.maps.Style.DARK) }

    LaunchedEffect(isHomeLightMap) {
        onLightThemeChanged(isHomeLightMap)
    }

    // Keep floating chrome (bottom navbar, glass menus) & system bars consistent across
    // Home, Trips, and Profile whenever the active map/app theme is Light Mode.
    val useLightChrome = selectedAnalyticsSession == null && isHomeLightMap

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowInsetsControllerCompat(window, view)
            controller.isAppearanceLightStatusBars = useLightChrome
            controller.isAppearanceLightNavigationBars = useLightChrome
        }
    }

    val hazeState = remember { HazeState() }
    val snackbarHostState = remember { SnackbarHostState() }

    var lastAnalyticsSession by remember { mutableStateOf<com.example.aste.data.db.entity.RideSessionEntity?>(null) }
    LaunchedEffect(selectedAnalyticsSession) {
        if (selectedAnalyticsSession != null) lastAnalyticsSession = selectedAnalyticsSession
    }
    val isShowingAnalytics = selectedAnalyticsSession != null

    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var analyticsTransformOrigin by remember { mutableStateOf(TransformOrigin.Center) }
    val updateAnalyticsOrigin: (Offset) -> Unit = { center ->
        val originX = if (rootSize.width > 0) (center.x / rootSize.width).coerceIn(0f, 1f) else 0.5f
        val originY = if (rootSize.height > 0) (center.y / rootSize.height).coerceIn(0f, 1f) else 0.5f
        analyticsTransformOrigin = TransformOrigin(originX, originY)
    }

    val saveableStateHolder = rememberSaveableStateHolder()
    var activeTabName by rememberSaveable { mutableStateOf(selectedItem.name) }
    var outgoingTabName by remember { mutableStateOf<String?>(null) }
    var transitionDirection by remember { mutableIntStateOf(1) }
    val transitionProgress = remember { Animatable(1f) }

    val tabSlideSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(selectedItem) {
        val current = BottomNavItem.entries.firstOrNull { it.name == activeTabName } ?: BottomNavItem.HOME
        if (selectedItem != current) {
            outgoingTabName = current.name
            transitionDirection = if (selectedItem.ordinal > current.ordinal) 1 else -1
            activeTabName = selectedItem.name
            transitionProgress.snapTo(0f)
            transitionProgress.animateTo(
                targetValue = 1f,
                animationSpec = tabSlideSpec
            )
            outgoingTabName = null
        }
    }

    val activeTab = remember(activeTabName) {
        BottomNavItem.entries.firstOrNull { it.name == activeTabName } ?: BottomNavItem.HOME
    }
    val outgoingTab = remember(outgoingTabName) {
        outgoingTabName?.let { name -> BottomNavItem.entries.firstOrNull { it.name == name } }
    }
    val mainBgColor = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootSize = it.size }
            .background(mainBgColor)
    ) {
        val tripSavedState by viewModel.tripSavedState.collectAsStateWithLifecycle()
        var savedTripSessionId by rememberSaveable { mutableStateOf<Long?>(null) }
        LaunchedEffect(savedTripSessionId) {
            val id = savedTripSessionId
            if (id != null && tripSavedState is LocationViewModel.TripSavedUiState.Hidden) {
                viewModel.restoreTripSavedSummary(id)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(mainBgColor)
        ) {
            val isHomeActive = activeTab == BottomNavItem.HOME
            val isHomeOutgoing = outgoingTab == BottomNavItem.HOME
            val showHomeLayer = isHomeActive || isHomeOutgoing
            val isOverlayToOverlay = activeTab != BottomNavItem.HOME &&
                outgoingTab != null &&
                outgoingTab != BottomNavItem.HOME

            // Keep HomeScreen continuously mounted beneath Trips/Profile so the Mapbox
            // TextureView is never destroyed/recreated (zero white flash, preserves camera state).
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (isHomeActive) 0f else -1f)
                    .graphicsLayer {
                        if (!showHomeLayer) {
                            alpha = 0f
                            return@graphicsLayer
                        }
                        val p = transitionProgress.value
                        if (outgoingTab == null) {
                            translationX = 0f
                            alpha = 1f
                        } else if (isHomeActive) {
                            // Returning to Home: Home drifts gently in from the left as overlay slides right
                            translationX = -(1f - p) * 0.24f * size.width
                            alpha = 0.65f + 0.35f * p
                        } else {
                            // Leaving Home: Home drifts left and subtly dims as overlay slides in from right
                            translationX = -p * 0.28f * size.width
                            alpha = 1f - 0.35f * p
                        }
                    }
            ) {
                HomeScreen(
                    hazeState = hazeState,
                    viewModel = viewModel,
                    transportModeIndex = selectedTransportMode,
                    isActive = selectedItem == BottomNavItem.HOME && !isShowingAnalytics && savedTripSessionId == null,
                    onSelectTransportMode = { index ->
                        selectedTransportMode = index
                    },
                    onOpenPowerSettings = { isTrackingSettingsOpen = true },
                    onMapLightModeChanged = { isHomeLightMap = it },
                    onMapStyleChanged = { homeMapStyleUri = it },
                    onSavingTripStart = { viewModel.beginSavingTrip() },
                    onTripSaved = { savedId ->
                        savedTripSessionId = savedId
                        viewModel.openTripSavedSummary(savedId)
                    }
                )
            }

            // Opaque backdrop strictly between Home and Trips/Profile during Trips <-> Profile
            // transitions so Light Mode map never bleeds through.
            if (isOverlayToOverlay || (activeTab != BottomNavItem.HOME && outgoingTab == null)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(0.2f)
                        .background(mainBgColor)
                )
            }

            // Render active & outgoing non-HOME tabs with GPU-only directional horizontal slide + subtle fade.
            // SaveableStateHolder preserves LazyColumn/ScrollState and filter selections across tab switches.
            val overlayTabsToRender = remember(activeTab, outgoingTab) {
                buildList {
                    if (outgoingTab != null && outgoingTab != BottomNavItem.HOME && outgoingTab != activeTab) {
                        add(outgoingTab)
                    }
                    if (activeTab != BottomNavItem.HOME) {
                        add(activeTab)
                    }
                }
            }

            overlayTabsToRender.forEach { tab ->
                key(tab.name) {
                    val isIncoming = tab == activeTab
                    val layerZ = when {
                        isIncoming && activeTab != BottomNavItem.HOME -> 1f
                        !isIncoming && activeTab == BottomNavItem.HOME -> 1f
                        else -> 0.5f
                    }
                    val tabModifier = Modifier
                        .fillMaxSize()
                        .zIndex(layerZ)
                        .graphicsLayer {
                            val p = transitionProgress.value
                            val dir = transitionDirection.toFloat()
                            if (outgoingTab == null) {
                                translationX = 0f
                                alpha = 1f
                            } else if (isIncoming) {
                                // New screen slides in from right (+32%) when forward, left (-32%) when reverse
                                translationX = (1f - p) * dir * 0.32f * size.width
                                alpha = (p * 1.35f).coerceIn(0f, 1f)
                            } else if (activeTab == BottomNavItem.HOME) {
                                // Returning to Home: outgoing overlay slides right and fades out cleanly
                                translationX = p * 0.32f * size.width
                                alpha = 1f - p
                            } else {
                                // Outgoing screen slides out opposite the incoming direction
                                translationX = -p * dir * 0.28f * size.width
                                alpha = 1f - 0.35f * p
                            }
                        }
                        .background(mainBgColor)
                        .let { base -> if (isIncoming) base.hazeSource(state = hazeState) else base }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}

                    Box(modifier = tabModifier) {
                        saveableStateHolder.SaveableStateProvider(tab.name) {
                            when (tab) {
                                BottomNavItem.HISTORY -> HistoryScreen(
                                    viewModel = viewModel,
                                    onTripSelected = { session -> selectedAnalyticsSessionId = session.id },
                                    onTripOriginChanged = updateAnalyticsOrigin,
                                    onStartTripClick = { selectedItemName = BottomNavItem.HOME.name },
                                    isLightTheme = isHomeLightMap,
                                    mapStyleUri = homeMapStyleUri,
                                    onViewAllAchievements = { selectedItemName = BottomNavItem.PROFILE.name }
                                )
                                BottomNavItem.PROFILE -> ProfileScreen(
                                    viewModel = viewModel,
                                    onTripSelected = { session -> selectedAnalyticsSessionId = session.id },
                                    onTripOriginChanged = updateAnalyticsOrigin,
                                    onStartTripClick = { selectedItemName = BottomNavItem.HOME.name },
                                    onOpenSettings = { isTrackingSettingsOpen = true },
                                    isLightTheme = isHomeLightMap
                                )
                                BottomNavItem.HOME -> {}
                            }
                        }
                    }
                }
            }
        }

        // Snackbar above bottom navigation bar for post-trip "View Analytics" CTA
        val isCompactHeight = LocalConfiguration.current.screenHeightDp < 480
        AnimatedVisibility(
            visible = !isShowingAnalytics,
            enter = fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .padding(bottom = if (isCompactHeight) 66.dp else 86.dp, start = 16.dp, end = 16.dp)
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = if (isHomeLightMap) MaterialTheme.colorScheme.surface else Color(0xFF1F2333),
                    contentColor = if (isHomeLightMap) MaterialTheme.colorScheme.onSurface else Color.White,
                    actionColor = if (isHomeLightMap) Color(0xFF059669) else Color(0xFF00E676),
                    shape = RoundedCornerShape(16.dp)
                )
            }
        }

        // Floating Liquid Glass Bottom Navigation Bar
        AnimatedVisibility(
            visible = !isShowingAnalytics,
            enter = fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            AppNavigationBar(
                selectedItem = selectedItem,
                onItemSelected = { selectedItemName = it.name },
                hazeState = hazeState,
                isLightChrome = useLightChrome
            )
        }

        // Standalone full-screen Trip Analytics view: Scale + Fade (Shared Axis Z) from tapped tile
        AnimatedVisibility(
            visible = isShowingAnalytics,
            enter = scaleIn(
                initialScale = 0.80f,
                transformOrigin = analyticsTransformOrigin,
                animationSpec = MaterialTheme.motionScheme.slowSpatialSpec()
            ) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = scaleOut(
                targetScale = 0.82f,
                transformOrigin = analyticsTransformOrigin,
                animationSpec = MaterialTheme.motionScheme.slowSpatialSpec()
            ) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
        ) {
            val session = selectedAnalyticsSession ?: lastAnalyticsSession
            if (session != null) {
                TripAnalyticsScreen(
                    session = session,
                    viewModel = viewModel,
                    onBack = { selectedAnalyticsSessionId = null },
                    onDeleted = { selectedAnalyticsSessionId = null }
                )
            }
        }

        val isShowingTripSaved = tripSavedState !is LocationViewModel.TripSavedUiState.Hidden
        var lastTripSavedState by remember {
            mutableStateOf<LocationViewModel.TripSavedUiState>(LocationViewModel.TripSavedUiState.Hidden)
        }
        LaunchedEffect(tripSavedState) {
            if (tripSavedState !is LocationViewModel.TripSavedUiState.Hidden) {
                lastTripSavedState = tripSavedState
            }
        }

        AnimatedVisibility(
            visible = isShowingTripSaved,
            enter = slideInVertically(
                animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
                initialOffsetY = { it / 5 }
            ) + fadeIn(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = slideOutVertically(
                animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(),
                targetOffsetY = { it / 5 }
            ) + fadeOut(animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec())
        ) {
            val renderedTripSavedState = if (isShowingTripSaved) tripSavedState else lastTripSavedState
            if (renderedTripSavedState !is LocationViewModel.TripSavedUiState.Hidden) {
                com.example.aste.ui.screens.home.TripSavedScreen(
                    uiState = renderedTripSavedState,
                    isLightTheme = isHomeLightMap,
                    mapStyleUri = homeMapStyleUri,
                    onRetry = { sessionId ->
                        viewModel.openTripSavedSummary(sessionId)
                    },
                    onSaveMetadata = { sessionId, title, note, effort ->
                        viewModel.saveTripMetadata(sessionId, title, note, effort)
                    },
                    onSharePng = { title ->
                        scope.launch {
                            viewModel.exportSummaryCardPng(
                                title = title,
                                isLight = isHomeLightMap,
                                mapStyleUri = homeMapStyleUri
                            ).onSuccess { intent -> context.startActivity(intent) }
                        }
                    },
                    onShareGpx = {
                        scope.launch {
                            viewModel.exportTripGpx()
                                .onSuccess { intent -> context.startActivity(intent) }
                        }
                    },
                    onViewAnalytics = { id ->
                        savedTripSessionId = null
                        viewModel.dismissTripSaved()
                        analyticsTransformOrigin = TransformOrigin.Center
                        selectedAnalyticsSessionId = id
                    },
                    onDone = {
                        savedTripSessionId = null
                        viewModel.dismissTripSaved()
                    }
                )
            }
        }

        // Floating frosted-glass Tracking & Power menu anchored below top-right button
        val powerPalette = rememberFloatingChromePalette(isLightChrome = useLightChrome)
        val accentGreen = Color(0xFF00E676)
        val switchColors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = accentGreen,
            checkedBorderColor = accentGreen,
            uncheckedThumbColor = if (useLightChrome) Color(0xFF6B7280) else Color(0xFFD0D4DE),
            uncheckedTrackColor = if (useLightChrome) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.14f),
            uncheckedBorderColor = Color.Transparent
        )

        FloatingGlassMenu(
            visible = isTrackingSettingsOpen,
            onDismiss = { isTrackingSettingsOpen = false },
            hazeState = hazeState,
            palette = powerPalette,
            topOffset = if (isCompactHeight) 54.dp else 58.dp,
            endOffset = 14.dp,
            width = 258.dp
        ) {
            // Section label
            Text(
                text = "TRACKING & POWER",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.9.sp,
                color = powerPalette.contentSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            // Background GPS toggle row
            GlassMenuToggleRow(
                icon = Icons.Default.GpsFixed,
                iconTint = if (trackingSettings.isTracking) accentGreen else powerPalette.contentPrimary,
                title = "Background GPS",
                subtitle = if (trackingSettings.isTracking) "Active" else "Auto on record",
                checked = trackingSettings.isTracking,
                palette = powerPalette,
                switchColors = switchColors,
                onCheckedChange = { isChecked ->
                    if (isChecked) viewModel.startTrackingService() else viewModel.stopTrackingService()
                }
            )

            // Location Puck Pulse toggle row
            GlassMenuToggleRow(
                icon = Icons.Default.RadioButtonChecked,
                iconTint = powerPalette.contentPrimary,
                title = "Puck Pulse",
                subtitle = "Position aura",
                checked = trackingSettings.isPulsingPuckEnabled,
                palette = powerPalette,
                switchColors = switchColors,
                onCheckedChange = { isChecked ->
                    viewModel.togglePulsingPuck(isChecked)
                }
            )

            FloatingGlassMenuDivider(palette = powerPalette)

            Text(
                text = "GPS POWER MODE",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.9.sp,
                color = powerPalette.contentSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )

            val powerItems = listOf(
                Triple(GpsPowerMode.HIGH_ACCURACY, "High Accuracy • 2s", Icons.Default.Bolt),
                Triple(GpsPowerMode.BALANCED, "Balanced • 10s", Icons.Default.Balance),
                Triple(GpsPowerMode.BATTERY_SAVER, "Battery Saver • 30s", Icons.Default.BatterySaver)
            )
            powerItems.forEach { (mode, label, icon) ->
                val isSelected = trackingSettings.powerMode == mode
                GlassMenuActionRow(
                    icon = icon,
                    label = label,
                    selected = isSelected,
                    accentColor = accentGreen,
                    palette = powerPalette,
                    onClick = {
                        viewModel.setGpsPowerMode(mode)
                        Toast.makeText(context, "GPS Power: ${label.substringBefore(" •")}", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}

@Composable
private fun GlassMenuToggleRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    palette: FloatingChromePalette,
    switchColors: SwitchColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(start = 16.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(19.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = palette.contentPrimary,
                maxLines = 1
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = palette.contentSecondary,
                maxLines = 1
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = switchColors,
            modifier = Modifier.scale(0.82f)
        )
    }
}

@Composable
private fun GlassMenuActionRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    accentColor: Color,
    palette: FloatingChromePalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) {
                    if (palette.isLight) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.10f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) accentColor else palette.contentPrimary.copy(alpha = 0.85f),
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = palette.contentPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = accentColor,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    AsteTheme {
        MainScreen()
    }
}
