package com.example.aste.ui.screens.home.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.example.aste.ui.components.BitChordMenuFrostDark
import com.example.aste.ui.screens.home.HomeAccentGreen

@Composable
internal fun StopTripConfirmDialog(
    activeModeName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1A1C28),
        title = {
            Text(
                text = "Finish Trip?",
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        },
        text = {
            Text(
                text = "Stop recording this $activeModeName trip and save it to Trips?",
                color = Color.White.copy(alpha = 0.75f)
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Save Trip", color = HomeAccentGreen, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Keep Going", color = Color.White.copy(alpha = 0.7f))
            }
        }
    )
}

@Composable
internal fun BackgroundLocationRationaleDialog(
    onAllow: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BitChordMenuFrostDark,
        title = {
            Text(
                text = "Background Location",
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        },
        text = {
            Text(
                text = "Allow location access all the time so your trip keeps recording accurately when the screen is off or you switch apps.",
                color = Color.White.copy(alpha = 0.78f)
            )
        },
        confirmButton = {
            TextButton(onClick = onAllow) {
                Text("Allow", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Not Now", color = Color.White.copy(alpha = 0.7f))
            }
        }
    )
}
