package com.example.aste.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.example.aste.ui.viewmodel.LocationViewModel
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch

@OptIn(ExperimentalHazeApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
    var isHomeLightMap by remember { mutableStateOf(false) }
    var homeMapStyleUri by remember { mutableStateOf(com.mapbox.maps.Style.DARK) }

    val useLightChrome = selectedAnalyticsSession == null &&
        selectedItem == BottomNavItem.HOME &&
        isHomeLightMap

    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowInsetsControllerCompat(window, view).isAppearanceLightStatusBars = useLightChrome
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootSize = it.size }
            .background(Color(0xFF0F111A))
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
                .background(Color(0xFF0F111A))
        ) {
            // Keep HomeScreen continuously mounted beneath Trips/Profile so the Mapbox
            // TextureView is never destroyed/recreated (eliminates white flash & keeps camera state).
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
                onTripSaved = { savedId ->
                    savedTripSessionId = savedId
                    viewModel.openTripSavedSummary(savedId)
                }
            )

            // Remember last non-HOME tab so fading back to HOME keeps the exiting screen visible.
            var lastOverlayTabName by rememberSaveable { mutableStateOf(BottomNavItem.HISTORY.name) }
            LaunchedEffect(selectedItem) {
                if (selectedItem != BottomNavItem.HOME) {
                    lastOverlayTabName = selectedItem.name
                }
            }
            val displayedOverlayTab = if (selectedItem != BottomNavItem.HOME) {
                selectedItem
            } else {
                BottomNavItem.entries.firstOrNull { it.name == lastOverlayTabName } ?: BottomNavItem.HISTORY
            }

            // HyperOS-style Crossfade easing: quick responsive launch with long silky settle.
            val hyperOsEase = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }

            // Keep the opaque dark backdrop at 100% opacity while switching Trips <-> Profile
            // so the map underneath (especially Light Mode) never bleeds through.
            AnimatedVisibility(
                visible = selectedItem != BottomNavItem.HOME,
                enter = slideInHorizontally(
                    animationSpec = tween(durationMillis = 420, easing = hyperOsEase),
                    initialOffsetX = { fullWidth -> fullWidth / 3 }
                ) + scaleIn(
                    initialScale = 0.90f,
                    animationSpec = tween(durationMillis = 420, easing = hyperOsEase)
                ) + fadeIn(
                    animationSpec = tween(durationMillis = 360, easing = hyperOsEase)
                ),
                exit = slideOutHorizontally(
                    animationSpec = tween(durationMillis = 380, easing = hyperOsEase),
                    targetOffsetX = { fullWidth -> fullWidth / 3 }
                ) + scaleOut(
                    targetScale = 0.90f,
                    animationSpec = tween(durationMillis = 380, easing = hyperOsEase)
                ) + fadeOut(
                    animationSpec = tween(durationMillis = 320, easing = hyperOsEase)
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0F111A))
                        .hazeSource(state = hazeState)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    // HyperOS-style Crossfade: outgoing tab recedes (scale down + drift + fade out)
                    // simultaneously as incoming tab slides/scales in over it.
                    AnimatedContent(
                        targetState = displayedOverlayTab,
                        transitionSpec = {
                            val forward = targetState.ordinal > initialState.ordinal
                            val enter = slideInHorizontally(
                                animationSpec = tween(durationMillis = 420, easing = hyperOsEase),
                                initialOffsetX = { fullWidth -> if (forward) fullWidth / 3 else -fullWidth / 3 }
                            ) + scaleIn(
                                initialScale = 0.90f,
                                animationSpec = tween(durationMillis = 420, easing = hyperOsEase)
                            ) + fadeIn(
                                animationSpec = tween(durationMillis = 360, easing = hyperOsEase)
                            )

                            val exit = slideOutHorizontally(
                                animationSpec = tween(durationMillis = 420, easing = hyperOsEase),
                                targetOffsetX = { fullWidth -> if (forward) -fullWidth / 5 else fullWidth / 5 }
                            ) + scaleOut(
                                targetScale = 0.88f,
                                animationSpec = tween(durationMillis = 420, easing = hyperOsEase)
                            ) + fadeOut(
                                animationSpec = tween(durationMillis = 340, easing = hyperOsEase)
                            )

                            (enter togetherWith exit).apply {
                                targetContentZIndex = 1f
                            }
                        },
                        label = "tabHyperOsCrossfade"
                    ) { tab ->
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
                                onOpenSettings = { isTrackingSettingsOpen = true }
                            )
                            BottomNavItem.HOME -> {}
                        }
                    }
                }
            }
        }

        // Snackbar above bottom navigation bar for post-trip "View Analytics" CTA
        val isCompactHeight = LocalConfiguration.current.screenHeightDp < 480
        AnimatedVisibility(
            visible = !isShowingAnalytics,
            enter = fadeIn(animationSpec = tween(320)),
            exit = fadeOut(animationSpec = tween(260)),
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
                    containerColor = Color(0xFF1F2333),
                    contentColor = Color.White,
                    actionColor = Color(0xFF00E676),
                    shape = RoundedCornerShape(16.dp)
                )
            }
        }

        // Floating Liquid Glass Bottom Navigation Bar
        AnimatedVisibility(
            visible = !isShowingAnalytics,
            enter = fadeIn(animationSpec = tween(320)),
            exit = fadeOut(animationSpec = tween(260)),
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
                animationSpec = tween(durationMillis = 460, easing = FastOutSlowInEasing)
            ) + fadeIn(animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)),
            exit = scaleOut(
                targetScale = 0.82f,
                transformOrigin = analyticsTransformOrigin,
                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
            ) + fadeOut(animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing))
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

        if (tripSavedState !is LocationViewModel.TripSavedUiState.Hidden) {
            val context = androidx.compose.ui.platform.LocalContext.current
            com.example.aste.ui.screens.home.TripSavedScreen(
                uiState = tripSavedState,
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
                iconTint = if (uiState.isTracking) accentGreen else powerPalette.contentPrimary,
                title = "Background GPS",
                subtitle = if (uiState.isTracking) "Active" else "Auto on record",
                checked = uiState.isTracking,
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
                checked = uiState.isPulsingPuckEnabled,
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
                val isSelected = uiState.powerMode == mode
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
