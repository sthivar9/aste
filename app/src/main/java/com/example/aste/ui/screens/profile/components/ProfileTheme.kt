package com.example.aste.ui.screens.profile.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Adaptive Light/Dark palette tokens for the frameless Profile screen, aligned with
 * the shared Trips/AstePalette design system.
 */
@Immutable
internal data class ProfileColorScheme(
    val isLight: Boolean,
    val Background: Color,
    val Surface: Color,
    val SurfaceElevated: Color,
    val Hairline: Color,
    val Border: Color,
    val ChartGrid: Color,
    val ChartTooltipBorder: Color,
    val LockedRing: Color,
    val TextPrimary: Color,
    val TextSecondary: Color,
    val TextMuted: Color,
    val Cyan: Color,
    val Blue: Color,
    val BlueActiveTab: Color,
    val BlueSoft: Color,
    val ProText: Color,
    val Green: Color,
    val Orange: Color,
    val Gold: Color,
    val GoldSoft: Color,
    val Purple: Color,
    val BikeAccent: Color,
    val WalkAccent: Color,
    val CarAccent: Color,
    val OnGreenButton: Color
)

internal val DarkProfileColors = ProfileColorScheme(
    isLight = false,
    Background = Color(0xFF0D1117),
    Surface = Color(0xFF161B22),
    SurfaceElevated = Color(0xFF1E2633),
    Hairline = Color.White.copy(alpha = 0.09f),
    Border = Color.White.copy(alpha = 0.12f),
    ChartGrid = Color.White.copy(alpha = 0.12f),
    ChartTooltipBorder = Color(0xFFA855F7).copy(alpha = 0.55f),
    LockedRing = Color(0xFF28313E),
    TextPrimary = Color(0xFFFFFFFF),
    TextSecondary = Color(0xFF8B949E),
    TextMuted = Color(0xFF6E7681),
    Cyan = Color(0xFF22D3EE),
    Blue = Color(0xFF3B82F6),
    BlueActiveTab = Color(0xFF3B82F6),
    BlueSoft = Color(0xFF3B82F6).copy(alpha = 0.15f),
    ProText = Color(0xFF60A5FA),
    Green = Color(0xFF10B981),
    Orange = Color(0xFFFF8A2B),
    Gold = Color(0xFFFBBF24),
    GoldSoft = Color(0xFFFBBF24).copy(alpha = 0.14f),
    Purple = Color(0xFFA855F7),
    BikeAccent = Color(0xFFFF8A2B),
    WalkAccent = Color(0xFF10B981),
    CarAccent = Color(0xFF38BDF8),
    OnGreenButton = Color(0xFF071A10)
)

internal val LightProfileColors = ProfileColorScheme(
    isLight = true,
    Background = Color(0xFFF6F8FA),
    Surface = Color(0xFFFFFFFF),
    SurfaceElevated = Color(0xFFFFFFFF),
    Hairline = Color(0xFFE2E8F0),
    Border = Color(0xFFE2E8F0),
    ChartGrid = Color(0xFFCBD5E1),
    ChartTooltipBorder = Color(0xFFCBD5E1),
    LockedRing = Color(0xFFCBD5E1),
    TextPrimary = Color(0xFF0F172A),
    TextSecondary = Color(0xFF64748B),
    TextMuted = Color(0xFF94A3B8),
    Cyan = Color(0xFF0284C7),
    Blue = Color(0xFF2563EB),
    BlueActiveTab = Color(0xFF3B82F6),
    BlueSoft = Color(0xFFDBEAFE),
    ProText = Color(0xFF1D4ED8),
    Green = Color(0xFF059669),
    Orange = Color(0xFFEA580C),
    Gold = Color(0xFFB45309),
    GoldSoft = Color(0xFFFEF3C7),
    Purple = Color(0xFF7C3AED),
    BikeAccent = Color(0xFFEA580C),
    WalkAccent = Color(0xFF059669),
    CarAccent = Color(0xFF0284C7),
    OnGreenButton = Color.White
)

internal fun profileColorsFor(isLight: Boolean): ProfileColorScheme =
    if (isLight) LightProfileColors else DarkProfileColors

internal val LocalProfileColors = staticCompositionLocalOf { DarkProfileColors }

internal val ProfilePalette: ProfileColorScheme
    @Composable get() = LocalProfileColors.current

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
 * Smoothly fades in and slides up a major Profile section once per screen entry using
 * `MaterialTheme.motionScheme` (`defaultSpatialSpec` + `defaultEffectsSpec`), composited
 * as a single offscreen layer so internal dividers always fade uniformly with their parent.
 */
@Composable
internal fun ProfileStaggeredSection(
    visible: Boolean,
    delayMillis: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var revealed by remember { mutableStateOf(visible && delayMillis <= 0) }
    LaunchedEffect(visible, delayMillis) {
        if (visible) {
            if (delayMillis > 0) delay(delayMillis.toLong())
            revealed = true
        } else {
            revealed = false
        }
    }
    val offsetState = animateFloatAsState(
        targetValue = if (revealed) 0f else 18f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "profileSectionOffset_$delayMillis"
    )
    val alphaState = animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "profileSectionAlpha_$delayMillis"
    )
    Box(
        modifier = modifier.graphicsLayer {
            val a = alphaState.value.coerceIn(0f, 1f)
            compositingStrategy = if (a < 0.999f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            alpha = a
            translationY = offsetState.value.dp.toPx()
        }
    ) {
        content()
    }
}
