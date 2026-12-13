package com.example.aste.ui.screens

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.navigation.BottomNavItem
import com.example.aste.ui.components.AppNavigationBar
import com.example.aste.ui.components.BitChordGlassBorder
import com.example.aste.ui.components.BitChordMenuFrostDark
import com.example.aste.ui.screens.history.HistoryScreen
import com.example.aste.ui.screens.home.HomeScreen
import com.example.aste.ui.screens.profile.ProfileScreen
import com.example.aste.ui.theme.AsteTheme
import com.example.aste.ui.viewmodel.LocationViewModel
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    viewModel: LocationViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    
    var selectedItem by remember { mutableStateOf(BottomNavItem.HOME) }
    var isMenuOpen by remember { mutableStateOf(false) }
    var isTrackingSettingsOpen by remember { mutableStateOf(false) }
    var selectedTransportMode by remember { mutableIntStateOf(0) } // 0: Walk, 1: Bike, 2: Car
    var triggerOpenMapLayers by remember { mutableStateOf(false) }

    val hazeState = remember { HazeState() }
    val transportModes = listOf("Walk 🚶", "Bike 🚴", "Car 🚗")

    Box(modifier = modifier.fillMaxSize()) {
        // Content Canvas registered as Haze Source for Liquid Glass Blur Effect
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState)
        ) {
            // Conditional mounting guarantees active screen receives 100% of touch gestures
            if (selectedItem == BottomNavItem.HOME) {
                HomeScreen(
                    hazeState = hazeState,
                    viewModel = viewModel,
                    transportModeIndex = selectedTransportMode,
                    triggerOpenMapLayers = triggerOpenMapLayers,
                    onMapLayersTriggerHandled = { triggerOpenMapLayers = false }
                )
            }

            if (selectedItem == BottomNavItem.HISTORY) {
                HistoryScreen(viewModel = viewModel)
            }

            if (selectedItem == BottomNavItem.PROFILE) {
                ProfileScreen()
            }
        }

        // Top Liquid Glass Header Bar with Right Burger Menu Button
        GlassTopHeader(
            title = selectedItem.title,
            hazeState = hazeState,
            onMenuClick = { isMenuOpen = !isMenuOpen },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Floating Liquid Glass Bottom Navigation Bar (BitChord Style)
        AppNavigationBar(
            selectedItem = selectedItem,
            onItemSelected = { selectedItem = it },
            hazeState = hazeState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // Floating BitChord Top-Right Liquid Glass Menu Card
        if (isMenuOpen) {
            // Dismiss scrim on outside tap
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { isMenuOpen = false }
            ) {
                val menuShape = RoundedCornerShape(28.dp)

                Box(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(top = 70.dp, end = 16.dp)
                        .align(Alignment.TopEnd)
                        .width(300.dp)
                        .shadow(elevation = 16.dp, shape = menuShape, spotColor = Color.Black)
                        .clip(menuShape)
                        .border(
                            width = 1.dp,
                            color = BitChordGlassBorder,
                            shape = menuShape
                        )
                        .hazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(
                                containerColor = BitChordMenuFrostDark.copy(alpha = 0.92f)
                            )
                        ) {
                            inputScale = HazeInputScale.Fixed(0.33f)
                        }
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            text = "Quick Options",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )

                        // Mode of Transport Segmented Control (Walk, Bike, Car)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Mode of Transport",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.65f)
                            )

                            GlassSegmentedControl(
                                options = transportModes,
                                selectedIndex = selectedTransportMode,
                                onSelect = { index ->
                                    selectedTransportMode = index
                                    val modeName = when (index) {
                                        0 -> "Walking"
                                        1 -> "Biking"
                                        else -> "Driving"
                                    }
                                    Toast.makeText(context, "Mode set to $modeName", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))

                        // Map Layers Option
                        GlassMenuRow(
                            icon = Icons.Default.Layers,
                            title = "Map Layers",
                            subtitle = "Change map style layer",
                            onClick = {
                                isMenuOpen = false
                                triggerOpenMapLayers = true
                            }
                        )

                        // Tracking & Sync Option -> Opens Power & GPS Settings
                        GlassMenuRow(
                            icon = Icons.Default.Refresh,
                            title = "Tracking & Power Settings",
                            subtitle = if (uiState.isTracking) "Tracking Active • ${uiState.powerMode.title}" else "Tap to configure GPS power & tracking",
                            onClick = {
                                isMenuOpen = false
                                isTrackingSettingsOpen = true
                            }
                        )
                    }
                }
            }
        }

        // Liquid Glass Tracking & GPS Power Control Bottom Sheet
        if (isTrackingSettingsOpen) {
            ModalBottomSheet(
                onDismissRequest = { isTrackingSettingsOpen = false },
                containerColor = BitChordMenuFrostDark.copy(alpha = 0.94f),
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

                    // 1. Background Location Service Toggle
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

                    // 2. GPS Power Consumption Mode (High ⚡, Balanced ⚖️, Saver 🔋)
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

                    // 3. Mapbox Location Puck Pulsing Toggle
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

@Composable
fun GlassMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
    }
}

@OptIn(ExperimentalHazeApi::class, ExperimentalHazeMaterialsApi::class)
@Composable
fun GlassTopHeader(
    title: String,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    onMenuClick: () -> Unit = {}
) {
    val glassShape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .shadow(elevation = 10.dp, shape = glassShape, spotColor = Color.Black)
            .clip(glassShape)
            .border(
                width = 1.dp,
                color = BitChordGlassBorder,
                shape = glassShape
            )
            .hazeEffect(
                state = hazeState,
                style = HazeMaterials.regular(
                    containerColor = BitChordMenuFrostDark.copy(alpha = 0.78f)
                )
            ) {
                inputScale = HazeInputScale.Fixed(0.33f)
            }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            // Right Burger Menu Button (Three horizontal lines)
            IconButton(
                onClick = onMenuClick,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Menu Options",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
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
