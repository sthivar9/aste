package com.example.aste.ui.screens.profile.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Centralized dark charcoal-navy palette tokens and motion curves for the frameless Profile screen.
 */
internal object ProfilePalette {
    val Background = Color(0xFF0D1117)
    val Surface = Color(0xFF161B22)
    val SurfaceElevated = Color(0xFF1E2633)
    val Hairline = Color.White.copy(alpha = 0.09f)
    val Border = Color.White.copy(alpha = 0.12f)
    val TextPrimary = Color(0xFFF0F6FC)
    val TextSecondary = Color(0xFF8B949E)
    val TextMuted = Color(0xFF6E7681)

    val Cyan = Color(0xFF22D3EE)
    val Blue = Color(0xFF3B82F6)
    val BlueSoft = Color(0xFF3B82F6).copy(alpha = 0.15f)
    val Green = Color(0xFF10B981)
    val Orange = Color(0xFFFF8A2B)
    val Gold = Color(0xFFFBBF24)
    val GoldSoft = Color(0xFFFBBF24).copy(alpha = 0.14f)
    val Purple = Color(0xFFA855F7)

    val BikeAccent = Color(0xFFFF8A2B)
    val WalkAccent = Color(0xFF10B981)
    val CarAccent = Color(0xFF38BDF8)
}

internal val ProfileEaseOutCubic = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)

/**
 * Pure helper computing a simple, deterministic athlete level from trip count and total distance.
 * Level 1 starts at 0 trips and advances every 10 trips or 50 km.
 */
internal fun computeAthleteLevel(totalTrips: Int, totalDistanceKm: Double): Int {
    val fromTrips = (totalTrips.coerceAtLeast(0)) / 10
    val fromDistance = (totalDistanceKm.coerceAtLeast(0.0) / 50.0).toInt()
    return 1 + maxOf(fromTrips, fromDistance)
}

/**
 * Smoothly fades in and slides up a major Profile section once per screen entry.
 */
@Composable
internal fun ProfileStaggeredSection(
    visible: Boolean,
    delayMillis: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = 420,
            delayMillis = delayMillis,
            easing = ProfileEaseOutCubic
        ),
        label = "profileSection_$delayMillis"
    )
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress
            translationY = (1f - progress) * 18.dp.toPx()
        }
    ) {
        content()
    }
}
