package com.example.aste.ui.theme

import androidx.compose.ui.graphics.Color

data class AstePalette(
    val isLight: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val hairline: Color,
    val closeButtonBg: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val modeAccent: Color,
    val modeAccentSoft: Color,
    val prGold: Color,
    val prGoldSoft: Color,
    val statDuration: Color,
    val statAvgSpeed: Color,
    val statMaxSpeed: Color,
    val statClimb: Color,
    val statCurrentStreak: Color,
    val statLongestStreak: Color,
    val heroDistanceStart: Color,
    val heroDistanceMid: Color,
    val heroDistanceEnd: Color
)

fun modeAccentColor(transportMode: String): Color = when (transportMode) {
    "Walk" -> Color(0xFF10B981)
    "Bike" -> Color(0xFFF59E0B)
    "Car" -> Color(0xFF3B82F6)
    else -> Color(0xFF10B981)
}

fun astePaletteFor(isLight: Boolean, transportMode: String): AstePalette {
    val accent = modeAccentColor(transportMode)
    val heroStart = if (isLight) Color(0xFF0284C7) else Color(0xFF22D3EE)
    val heroMid = when {
        isLight && transportMode == "Bike" -> Color(0xFFEA580C)
        isLight -> Color(0xFF0F172A)
        transportMode == "Bike" -> Color(0xFFFF8A2B)
        transportMode == "Car" -> Color(0xFF60A5FA)
        else -> Color(0xFF34D399)
    }
    val heroEnd = when {
        !isLight && transportMode == "Bike" -> Color(0xFFFF4757)
        isLight && transportMode == "Bike" -> Color(0xFFDC2626)
        else -> accent
    }
    return if (isLight) {
        AstePalette(
            isLight = true,
            background = Color(0xFFF6F8FB),
            surface = Color(0xFFFFFFFF),
            surfaceElevated = Color(0xFFEEF2F7),
            border = Color(0xFFE2E8F0),
            hairline = Color(0xFF0F172A).copy(alpha = 0.09f),
            closeButtonBg = Color(0xFFE2E8F0).copy(alpha = 0.85f),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            modeAccent = accent,
            modeAccentSoft = accent.copy(alpha = 0.12f),
            prGold = Color(0xFFD97706),
            prGoldSoft = Color(0xFFFEF3C7),
            statDuration = Color(0xFF0284C7),
            statAvgSpeed = Color(0xFF059669),
            statMaxSpeed = Color(0xFFEA580C),
            statClimb = Color(0xFF7C3AED),
            statCurrentStreak = Color(0xFFEA580C),
            statLongestStreak = Color(0xFFD97706),
            heroDistanceStart = heroStart,
            heroDistanceMid = heroMid,
            heroDistanceEnd = heroEnd
        )
    } else {
        AstePalette(
            isLight = false,
            background = Color(0xFF0D1117),
            surface = Color(0xFF161B22),
            surfaceElevated = Color(0xFF1C232E),
            border = Color(0xFF28313E),
            hairline = Color.White.copy(alpha = 0.09f),
            closeButtonBg = Color(0xFF1E2532).copy(alpha = 0.90f),
            textPrimary = Color(0xFFF0F6FC),
            textSecondary = Color(0xFF8B949E),
            modeAccent = accent,
            modeAccentSoft = accent.copy(alpha = 0.16f),
            prGold = Color(0xFFFBBF24),
            prGoldSoft = Color(0xFFFBBF24).copy(alpha = 0.14f),
            statDuration = Color(0xFF38BDF8),
            statAvgSpeed = Color(0xFF34D399),
            statMaxSpeed = Color(0xFFFB923C),
            statClimb = Color(0xFFA78BFA),
            statCurrentStreak = Color(0xFFF97316),
            statLongestStreak = Color(0xFFFBBF24),
            heroDistanceStart = heroStart,
            heroDistanceMid = heroMid,
            heroDistanceEnd = heroEnd
        )
    }
}
