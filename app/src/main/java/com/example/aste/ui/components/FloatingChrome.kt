package com.example.aste.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

private val LightGlassSurface = Color(0xFFF5F6F8)
private val DarkContentPrimary = Color(0xFF12141C)

/**
 * Adaptive monochrome frosted-glass tokens shared across Home floating controls
 * and the floating bottom navigation bar so icons/text stay legible on both dark
 * and light map backgrounds.
 */
@Immutable
data class FloatingChromePalette(
    val isLight: Boolean,
    val glassSurface: Color,
    val fallbackSurface: Color,
    val border: Color,
    val contentPrimary: Color,
    val contentSecondary: Color,
    val activePill: Color,
    val shadowColor: Color
)

@Composable
fun rememberFloatingChromePalette(isLightChrome: Boolean): FloatingChromePalette {
    val animSpec = tween<Color>(durationMillis = 220)

    val glassSurface by animateColorAsState(
        targetValue = if (isLightChrome) LightGlassSurface.copy(alpha = 0.82f)
        else BitChordMenuFrostDark.copy(alpha = 0.80f),
        animationSpec = animSpec,
        label = "chromeGlassSurface"
    )
    val fallbackSurface by animateColorAsState(
        targetValue = if (isLightChrome) LightGlassSurface.copy(alpha = 0.90f)
        else BitChordMenuFrostDark.copy(alpha = 0.88f),
        animationSpec = animSpec,
        label = "chromeFallbackSurface"
    )
    val border by animateColorAsState(
        targetValue = if (isLightChrome) Color.Black.copy(alpha = 0.12f)
        else Color.White.copy(alpha = 0.16f),
        animationSpec = animSpec,
        label = "chromeBorder"
    )
    val contentPrimary by animateColorAsState(
        targetValue = if (isLightChrome) DarkContentPrimary else Color.White,
        animationSpec = animSpec,
        label = "chromeContentPrimary"
    )
    val contentSecondary by animateColorAsState(
        targetValue = if (isLightChrome) Color.Black.copy(alpha = 0.52f)
        else Color.White.copy(alpha = 0.55f),
        animationSpec = animSpec,
        label = "chromeContentSecondary"
    )
    val activePill by animateColorAsState(
        targetValue = if (isLightChrome) Color.Black.copy(alpha = 0.10f)
        else Color.White.copy(alpha = 0.22f),
        animationSpec = animSpec,
        label = "chromeActivePill"
    )
    val shadowColor by animateColorAsState(
        targetValue = if (isLightChrome) Color.Black.copy(alpha = 0.18f)
        else Color.Black.copy(alpha = 0.45f),
        animationSpec = animSpec,
        label = "chromeShadowColor"
    )

    return FloatingChromePalette(
        isLight = isLightChrome,
        glassSurface = glassSurface,
        fallbackSurface = fallbackSurface,
        border = border,
        contentPrimary = contentPrimary,
        contentSecondary = contentSecondary,
        activePill = activePill,
        shadowColor = shadowColor
    )
}

@OptIn(ExperimentalHazeApi::class)
fun Modifier.floatingGlass(
    hazeState: HazeState?,
    palette: FloatingChromePalette
): Modifier {
    return if (hazeState != null) {
        this.hazeEffect(
            state = hazeState,
            style = HazeDefaults.style(
                backgroundColor = palette.glassSurface,
                blurRadius = 22.dp
            )
        ) {
            inputScale = HazeInputScale.Fixed(0.33f)
        }
    } else {
        this.background(palette.fallbackSurface)
    }
}
