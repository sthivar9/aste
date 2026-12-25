package com.example.aste.ui.screens.home

import androidx.compose.ui.graphics.Color
import com.mapbox.maps.Style

internal val HomeAccentGreen = Color(0xFF00E676)
internal val HomeAccentAmber = Color(0xFFFFB74D)
internal val HomeAccentRed = Color(0xFFEF5350)

internal val HOME_TRANSPORT_MODES = listOf("Walk", "Bike", "Car")

data class MapLayerOption(
    val title: String,
    val styleUri: String,
    val description: String
)

internal val availableMapLayers = listOf(
    MapLayerOption("Dark Mode", Style.DARK, "Sleek dark vector map"),
    MapLayerOption("Satellite View", Style.SATELLITE_STREETS, "Satellite imagery & labels"),
    MapLayerOption("Light Mode", Style.LIGHT, "Bright high-contrast street map"),
    MapLayerOption("Traffic Night", Style.TRAFFIC_NIGHT, "Dark mode with live traffic"),
    MapLayerOption("Standard 3D", Style.STANDARD, "Mapbox 3D vector map with buildings")
)
