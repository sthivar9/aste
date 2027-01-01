package com.example.aste.ui.screens.history.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
internal data class AnalyticsColorScheme(
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val floatingSurface: Color,
    val hairline: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val green: Color,
    val orange: Color,
    val red: Color,
    val blue: Color,
    val cyan: Color,
    val purple: Color,
    val onGreen: Color,
    val scrimTop: Color
) {
    fun modeAccent(transportMode: String): Color = when (transportMode) {
        "Bike" -> orange
        "Car" -> cyan
        else -> green
    }
}

internal val DarkAnalyticsColors = AnalyticsColorScheme(
    isLight = false,
    background = Color(0xFF0D1117),
    surface = Color(0xFF161B22),
    surfaceElevated = Color(0xFF1E2633),
    floatingSurface = Color(0xFF161B22).copy(alpha = 0.92f),
    hairline = Color.White.copy(alpha = 0.09f),
    border = Color.White.copy(alpha = 0.13f),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF8B949E),
    textMuted = Color(0xFF6E7681),
    green = Color(0xFF10B981),
    orange = Color(0xFFFF8A2B),
    red = Color(0xFFEF5350),
    blue = Color(0xFF3B82F6),
    cyan = Color(0xFF38BDF8),
    purple = Color(0xFFA855F7),
    onGreen = Color(0xFF052E16),
    scrimTop = Color.Black.copy(alpha = 0.62f)
)

internal val LightAnalyticsColors = AnalyticsColorScheme(
    isLight = true,
    background = Color(0xFFF6F8FA),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFEEF2F6),
    floatingSurface = Color(0xFFFFFFFF).copy(alpha = 0.94f),
    hairline = Color(0xFFE2E8F0),
    border = Color(0xFFE2E8F0),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF64748B),
    textMuted = Color(0xFF94A3B8),
    green = Color(0xFF059669),
    orange = Color(0xFFEA580C),
    red = Color(0xFFDC2626),
    blue = Color(0xFF2563EB),
    cyan = Color(0xFF0284C7),
    purple = Color(0xFF7C3AED),
    onGreen = Color.White,
    scrimTop = Color(0xFFF6F8FA).copy(alpha = 0.90f)
)

internal fun analyticsColorsFor(isLight: Boolean): AnalyticsColorScheme =
    if (isLight) LightAnalyticsColors else DarkAnalyticsColors

internal val LocalAnalyticsColors = staticCompositionLocalOf { DarkAnalyticsColors }

internal val AnalyticsPalette: AnalyticsColorScheme
    @Composable get() = LocalAnalyticsColors.current
