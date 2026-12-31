package com.example.aste.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.example.aste.R

/**
 * Looping animated route/pin illustration for the empty Trips screen state.
 * Falls back cleanly to a subtle vector icon while the composition parses.
 */
@Composable
fun EmptyTripsLottie(
    modifier: Modifier = Modifier.size(120.dp),
    fallbackTint: Color = Color.White.copy(alpha = 0.45f)
) {
    val composition by rememberLottieComposition(
        LottieCompositionSpec.RawRes(R.raw.lottie_empty_trips)
    )
    val progress by animateLottieCompositionAsState(
        composition = composition,
        iterations = LottieConstants.IterateForever
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (composition != null) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                modifier = Modifier.matchParentSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = fallbackTint,
                modifier = Modifier.size(48.dp)
            )
        }
    }
}

/**
 * One-shot gold halo + cyan sparkle burst rendered behind newly unlocked achievement badges.
 * Uses a lambda `progress` provider so frames stay out of composition.
 */
@Composable
fun TrophyGlowLottie(
    play: Boolean,
    modifier: Modifier = Modifier.size(96.dp),
    showFallbackIcon: Boolean = false,
    fallbackTint: Color = Color(0xFFFACC15)
) {
    val composition by rememberLottieComposition(
        LottieCompositionSpec.RawRes(R.raw.lottie_trophy_glow)
    )
    val progress by animateLottieCompositionAsState(
        composition = composition,
        isPlaying = play,
        iterations = 1,
        restartOnPlay = true
    )

    Box(
        modifier = modifier.graphicsLayer {
            alpha = if (play) 1f else 0f
        },
        contentAlignment = Alignment.Center
    ) {
        if (composition != null) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                modifier = Modifier.matchParentSize()
            )
        } else if (showFallbackIcon) {
            Icon(
                imageVector = Icons.Default.EmojiEvents,
                contentDescription = null,
                tint = fallbackTint,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

/**
 * Looping emerald terrain ridge animation for background Open-Meteo DEM elevation sync states.
 */
@Composable
fun ElevationSyncLottie(
    modifier: Modifier = Modifier.size(28.dp),
    fallbackTint: Color = Color(0xFF66BB6A)
) {
    val composition by rememberLottieComposition(
        LottieCompositionSpec.RawRes(R.raw.lottie_elevation_sync)
    )
    val progress by animateLottieCompositionAsState(
        composition = composition,
        iterations = LottieConstants.IterateForever
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (composition != null) {
            LottieAnimation(
                composition = composition,
                progress = { progress },
                modifier = Modifier.matchParentSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.Terrain,
                contentDescription = null,
                tint = fallbackTint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
