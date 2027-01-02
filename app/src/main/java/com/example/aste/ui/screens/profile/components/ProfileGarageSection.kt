package com.example.aste.ui.screens.profile.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.VehicleEntity
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.viewmodel.VehicleWithStats
import com.example.aste.utils.TripAnalytics
import java.util.Locale

private val DestructiveRed = Color(0xFFEF4444)

@Composable
internal fun ProfileGarageSection(
    vehiclesWithStats: List<VehicleWithStats>,
    selectedFilterVehicleId: Long?,
    onToggleVehicleFilter: (Long) -> Unit,
    onAddVehicleClick: () -> Unit,
    onEditVehicleClick: (VehicleEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section Header + Add button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "GARAGE",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                    color = ProfilePalette.TextSecondary
                )
                if (selectedFilterVehicleId != null) {
                    Text(
                        text = "Filtering stats by selected vehicle · tap again to clear",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 11.sp,
                        color = ProfilePalette.Cyan
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = ProfilePalette.Surface,
                border = BorderStroke(1.dp, ProfilePalette.Border),
                modifier = Modifier.clickable(onClick = onAddVehicleClick)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Add vehicle",
                        tint = ProfilePalette.Green,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Add Vehicle",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ProfilePalette.TextPrimary
                    )
                }
            }
        }

        if (vehiclesWithStats.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ProfilePalette.Surface,
                border = BorderStroke(1.dp, ProfilePalette.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clickable(onClick = onAddVehicleClick)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null,
                        tint = ProfilePalette.Cyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Add your bike or car",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = ProfilePalette.TextPrimary
                        )
                        Text(
                            text = "Track live odometers, top speeds, and per-vehicle trip stats.",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 12.sp,
                            color = ProfilePalette.TextSecondary
                        )
                    }
                }
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = vehiclesWithStats,
                    key = { it.vehicle.id }
                ) { item ->
                    val isSelected = selectedFilterVehicleId == item.vehicle.id
                    GarageVehicleCard(
                        item = item,
                        isSelected = isSelected,
                        onClick = { onToggleVehicleFilter(item.vehicle.id) },
                        onEditClick = { onEditVehicleClick(item.vehicle) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GarageVehicleCard(
    item: VehicleWithStats,
    isSelected: Boolean,
    onClick: () -> Unit,
    onEditClick: () -> Unit
) {
    val vehicle = item.vehicle
    val isCar = vehicle.type == "Car"
    val accent = if (isCar) ProfilePalette.Green else ProfilePalette.Cyan
    val icon = if (isCar) Icons.Default.DirectionsCar else Icons.AutoMirrored.Filled.DirectionsBike

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) accent.copy(alpha = 0.12f) else ProfilePalette.Surface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) accent.copy(alpha = 0.75f) else ProfilePalette.Border
        ),
        modifier = Modifier
            .width(214.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = vehicle.type,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = vehicle.name,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = ProfilePalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit ${vehicle.name}",
                        tint = ProfilePalette.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // Live Odometer readout
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "ODOMETER",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = accent
                )
                Text(
                    text = String.format(Locale.US, "%,.1f km", item.liveOdometerKm),
                    style = TextStyle(
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ProfilePalette.TextPrimary,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
            }

            // Footer metadata (Trips, Top Speed, Default tag)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val topSpeedText = if (item.topSpeedKmH > 0.0) {
                    " · ${TripAnalytics.formatSpeedValue(item.topSpeedKmH)} km/h"
                } else {
                    ""
                }
                Text(
                    text = "${item.tripCount} trips$topSpeedText",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = ProfilePalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (vehicle.isDefault) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "DEFAULT",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = accent
                    )
                }
            }
        }
    }
}

@Composable
internal fun VehicleEditorDialog(
    existingVehicle: VehicleEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, type: String, initialOdometerKm: Double, makeDefault: Boolean) -> Unit,
    onDelete: ((Long) -> Unit)? = null
) {
    var name by remember(existingVehicle?.id) { mutableStateOf(existingVehicle?.name ?: "") }
    var type by remember(existingVehicle?.id) { mutableStateOf(existingVehicle?.type ?: "Bike") }
    var odometerText by remember(existingVehicle?.id) {
        mutableStateOf(
            if (existingVehicle != null && existingVehicle.initialOdometerKm > 0.0) {
                String.format(Locale.US, "%.1f", existingVehicle.initialOdometerKm)
            } else {
                ""
            }
        )
    }
    var makeDefault by remember(existingVehicle?.id) {
        mutableStateOf(existingVehicle?.isDefault ?: true)
    }

    val parsedOdo = odometerText.trim().toDoubleOrNull() ?: 0.0
    val canSave = name.trim().isNotEmpty() && (odometerText.isBlank() || odometerText.trim().toDoubleOrNull() != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ProfilePalette.Surface,
        title = {
            Text(
                text = if (existingVehicle == null) "Add Vehicle" else "Edit Vehicle",
                fontFamily = PlusJakartaSansFontFamily,
                fontWeight = FontWeight.Bold,
                color = ProfilePalette.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Bike / Car Type Selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Bike", "Car").forEach { option ->
                        val selected = type == option
                        val accent = if (option == "Car") ProfilePalette.Green else ProfilePalette.Cyan
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) accent.copy(alpha = 0.16f) else ProfilePalette.Background,
                            border = BorderStroke(
                                1.dp,
                                if (selected) accent.copy(alpha = 0.7f) else ProfilePalette.Border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { type = option }
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (option == "Car") {
                                        Icons.Default.DirectionsCar
                                    } else {
                                        Icons.AutoMirrored.Filled.DirectionsBike
                                    },
                                    contentDescription = option,
                                    tint = if (selected) accent else ProfilePalette.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = option,
                                    fontFamily = PlusJakartaSansFontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) accent else ProfilePalette.TextSecondary
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(36) },
                    label = { Text("Vehicle Name (e.g. Beat, Pulsar)", fontFamily = PlusJakartaSansFontFamily) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ProfilePalette.TextPrimary,
                        unfocusedTextColor = ProfilePalette.TextPrimary,
                        focusedBorderColor = ProfilePalette.Cyan,
                        unfocusedBorderColor = ProfilePalette.Border,
                        focusedLabelColor = ProfilePalette.Cyan,
                        unfocusedLabelColor = ProfilePalette.TextSecondary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = odometerText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d*$"))) {
                            odometerText = input
                        }
                    },
                    label = { Text("Starting Odometer (km)", fontFamily = PlusJakartaSansFontFamily) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = ProfilePalette.TextPrimary,
                        unfocusedTextColor = ProfilePalette.TextPrimary,
                        focusedBorderColor = ProfilePalette.Cyan,
                        unfocusedBorderColor = ProfilePalette.Border,
                        focusedLabelColor = ProfilePalette.Cyan,
                        unfocusedLabelColor = ProfilePalette.TextSecondary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Default for $type trips",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 13.sp,
                        color = ProfilePalette.TextPrimary
                    )
                    Switch(
                        checked = makeDefault,
                        onCheckedChange = { makeDefault = it }
                    )
                }

                if (existingVehicle != null && onDelete != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    TextButton(
                        onClick = { onDelete(existingVehicle.id) },
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Text(
                            text = "Delete Vehicle (keeps trip history)",
                            fontFamily = PlusJakartaSansFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DestructiveRed
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = { onSave(name.trim(), type, parsedOdo, makeDefault) }
            ) {
                Text(
                    text = "Save",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = if (canSave) ProfilePalette.Green else ProfilePalette.TextSecondary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cancel",
                    fontFamily = PlusJakartaSansFontFamily,
                    color = ProfilePalette.TextSecondary
                )
            }
        }
    )
}