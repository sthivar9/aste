package com.example.aste.ui.screens.home.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.components.BitChordMenuFrostDark
import com.example.aste.ui.screens.home.HomeAccentGreen
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.theme.pressScale
import com.example.aste.ui.theme.rememberPressInteractionSource

@Composable
internal fun StopTripConfirmDialog(
    visible: Boolean,
    activeModeName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    BackHandler(enabled = visible, onBack = onDismiss)

    Box(modifier = Modifier.fillMaxSize()) {
        // Smoothly fading dark backdrop scrim
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        // Crisp scale-in / scale-out dialog surface
        AnimatedVisibility(
            visible = visible,
            enter = scaleIn(
                initialScale = 0.92f,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
            ) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = scaleOut(
                targetScale = 0.95f,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
            ) + fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec()),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 28.dp)
        ) {
            Surface(
                color = Color(0xFF161B22),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                Column(modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp)) {
                    Text(
                        text = "Finish Trip?",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF0F6FC)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Stop recording this $activeModeName trip and save it to Trips?",
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = Color(0xFF8B949E)
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val keepInteraction = rememberPressInteractionSource()
                        Box(
                            modifier = Modifier
                                .pressScale(keepInteraction)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    interactionSource = keepInteraction,
                                    indication = LocalIndication.current,
                                    onClick = onDismiss
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Keep Going",
                                fontFamily = PlusJakartaSansFontFamily,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF8B949E)
                            )
                        }

                        val saveInteraction = rememberPressInteractionSource()
                        Box(
                            modifier = Modifier
                                .pressScale(saveInteraction)
                                .clip(RoundedCornerShape(12.dp))
                                .background(HomeAccentGreen.copy(alpha = 0.16f))
                                .clickable(
                                    interactionSource = saveInteraction,
                                    indication = LocalIndication.current,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onConfirm()
                                    }
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Save Trip",
                                fontFamily = PlusJakartaSansFontFamily,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = HomeAccentGreen
                            )
                        }
                    }
                }
            }
        }
    }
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
