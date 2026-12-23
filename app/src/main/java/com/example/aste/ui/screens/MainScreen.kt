package com.example.aste.ui.screens

import android.app.Activity
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.navigation.BottomNavItem
import com.example.aste.ui.components.AppNavigationBar
import com.example.aste.ui.components.BitChordMenuFrostDark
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F111A))
    ) {
        // Standalone full-screen Trip Analytics view (hides bottom nav bar)
        if (selectedAnalyticsSession != null) {
            TripAnalyticsScreen(
                session = selectedAnalyticsSession,
                viewModel = viewModel,
                onBack = { selectedAnalyticsSessionId = null },
                onDeleted = { selectedAnalyticsSessionId = null }
            )
        } else {
            // Content Canvas registered as Haze Source for floating bottom navigation bar
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0F111A))
                    .hazeSource(state = hazeState)
            ) {
                // Keep HomeScreen continuously mounted beneath Trips/Profile so the Mapbox
                // TextureView is never destroyed/recreated (eliminates white flash & keeps camera state).
                HomeScreen(
                    hazeState = hazeState,
                    viewModel = viewModel,
                    transportModeIndex = selectedTransportMode,
                    onSelectTransportMode = { index ->
                        selectedTransportMode = index
                    },
                    onOpenPowerSettings = { isTrackingSettingsOpen = true },
                    onMapLightModeChanged = { isHomeLightMap = it },
                    onTripSaved = { savedId ->
                        scope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = "Trip saved",
                                actionLabel = "View",
                                duration = SnackbarDuration.Long
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                selectedAnalyticsSessionId = savedId
                            }
                        }
                    }
                )

                // Opaque overlays for Trips and Profile (intercept stray taps so map underneath never pans)
                if (selectedItem != BottomNavItem.HOME) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0F111A))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                    ) {
                        if (selectedItem == BottomNavItem.HISTORY) {
                            HistoryScreen(
                                viewModel = viewModel,
                                onTripSelected = { session -> selectedAnalyticsSessionId = session.id },
                                onStartTripClick = { selectedItemName = BottomNavItem.HOME.name }
                            )
                        }

                        if (selectedItem == BottomNavItem.PROFILE) {
                            ProfileScreen(
                                viewModel = viewModel,
                                onTripSelected = { session -> selectedAnalyticsSessionId = session.id },
                                onStartTripClick = { selectedItemName = BottomNavItem.HOME.name },
                                onOpenSettings = { isTrackingSettingsOpen = true }
                            )
                        }
                    }
                }
            }

            // Snackbar above bottom navigation bar for post-trip "View Analytics" CTA
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 86.dp, start = 16.dp, end = 16.dp)
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = Color(0xFF1F2333),
                    contentColor = Color.White,
                    actionColor = Color(0xFF00E676),
                    shape = RoundedCornerShape(16.dp)
                )
            }

            // Floating Liquid Glass Bottom Navigation Bar
            AppNavigationBar(
                selectedItem = selectedItem,
                onItemSelected = { selectedItemName = it.name },
                hazeState = hazeState,
                isLightChrome = useLightChrome,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        // Tracking & GPS Power Control Bottom Sheet (opened from Home & Profile)
        if (isTrackingSettingsOpen) {
            ModalBottomSheet(
                onDismissRequest = { isTrackingSettingsOpen = false },
                containerColor = BitChordMenuFrostDark.copy(alpha = 0.96f),
                scrimColor = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Tracking & Power Controls",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF767680).copy(alpha = 0.18f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Background GPS Service",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = if (uiState.isTracking) "Active • Screen-off GPS enabled" else "Stopped • Tap switch to start",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }

                        Switch(
                            checked = uiState.isTracking,
                            onCheckedChange = { isChecked ->
                                if (isChecked) viewModel.startTrackingService() else viewModel.stopTrackingService()
                            }
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "GPS Power Consumption",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = uiState.powerMode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )

                        val powerModes = GpsPowerMode.entries
                        val powerOptions = powerModes.map { it.title }
                        val currentPowerIndex = powerModes.indexOf(uiState.powerMode)

                        GlassSegmentedControl(
                            options = powerOptions,
                            selectedIndex = if (currentPowerIndex >= 0) currentPowerIndex else 0,
                            onSelect = { index ->
                                val selectedMode = powerModes[index]
                                viewModel.setGpsPowerMode(selectedMode)
                                Toast.makeText(context, "GPS Power Mode: ${selectedMode.title}", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF767680).copy(alpha = 0.18f))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mapbox Location Puck Pulse",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Show pulsing aura blue dot on map",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.65f)
                            )
                        }

                        Switch(
                            checked = uiState.isPulsingPuckEnabled,
                            onCheckedChange = { isChecked ->
                                viewModel.togglePulsingPuck(isChecked)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
fun GlassSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val trackShape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(Color(0xFF767680).copy(alpha = 0.24f))
            .padding(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, option ->
                val isSelected = selectedIndex == index
                val pillColor by animateColorAsState(
                    targetValue = if (isSelected) Color(0xFF636366) else Color.Transparent,
                    animationSpec = tween(durationMillis = 200),
                    label = "pillColor"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else Color.White.copy(alpha = 0.6f),
                    animationSpec = tween(durationMillis = 200),
                    label = "textColor"
                )

                val pillShape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(pillColor)
                        .clickable { onSelect(index) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor
                    )
                }
            }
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
