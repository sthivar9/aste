package com.example.aste.ui.screens.profile.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import com.example.aste.ui.theme.PlusJakartaSansFontFamily

@Composable
internal fun EditNameDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ProfilePalette.Surface,
        title = {
            Text(
                text = "Display Name",
                fontFamily = PlusJakartaSansFontFamily,
                color = ProfilePalette.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 32) text = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = "Your name",
                        fontFamily = PlusJakartaSansFontFamily,
                        color = ProfilePalette.TextMuted
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = ProfilePalette.TextPrimary,
                    unfocusedTextColor = ProfilePalette.TextPrimary,
                    focusedBorderColor = ProfilePalette.Cyan,
                    unfocusedBorderColor = ProfilePalette.Border
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) {
                Text(
                    text = "Save",
                    fontFamily = PlusJakartaSansFontFamily,
                    color = ProfilePalette.Cyan,
                    fontWeight = FontWeight.Bold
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
