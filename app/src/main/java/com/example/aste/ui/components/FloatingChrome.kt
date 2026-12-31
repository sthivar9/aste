package com.example.aste.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Dp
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
    val animSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec<Color>()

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

/**
 * Floating translucent glass popover menu anchored near the top-end corner,
 * blooming directly from the trigger button instead of taking over the screen
 * like a ModalBottomSheet.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun FloatingGlassMenu(
    visible: Boolean,
    onDismiss: () -> Unit,
    hazeState: HazeState?,
    palette: FloatingChromePalette,
    topOffset: Dp = 60.dp,
    endOffset: Dp = 14.dp,
    width: Dp = 256.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(enabled = visible, onBack = onDismiss)

    val menuShape = RoundedCornerShape(24.dp)
    val scrimColor = if (palette.isLight) Color.Black.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.22f)
    val menuBaseColor = if (palette.isLight) LightGlassSurface.copy(alpha = 0.72f) else Color(0xFF141720).copy(alpha = 0.62f)
    val rimColor = if (palette.isLight) Color.Black.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.22f)

    // Subtle tap-outside backdrop (keeps map visible & vibrant behind the glass)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.defaultEffectsSpec()),
        exit = fadeOut(animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.defaultEffectsSpec())
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                )
            )
            .padding(top = topOffset, end = endOffset, bottom = 16.dp),
        contentAlignment = Alignment.TopEnd
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = scaleIn(
                initialScale = 0.82f,
                transformOrigin = TransformOrigin(0.90f, 0f),
                animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.defaultSpatialSpec()
            ) + fadeIn(animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = scaleOut(
                targetScale = 0.86f,
                transformOrigin = TransformOrigin(0.90f, 0f),
                animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.defaultSpatialSpec()
            ) + fadeOut(animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec())
        ) {
            val glassMod = if (hazeState != null) {
                Modifier.hazeEffect(
                    state = hazeState,
                    style = HazeDefaults.style(
                        backgroundColor = menuBaseColor,
                        blurRadius = 28.dp
                    )
                ) {
                    inputScale = HazeInputScale.Fixed(0.35f)
                }
            } else {
                Modifier.background(palette.fallbackSurface)
            }

            Column(
                modifier = Modifier
                    .width(width)
                    .shadow(elevation = 16.dp, shape = menuShape, spotColor = palette.shadowColor)
                    .clip(menuShape)
                    .then(glassMod)
                    // Subtle vertical sheen overlay for crisp Liquid Glass readability
                    .background(
                        Brush.verticalGradient(
                            colors = if (palette.isLight) {
                                listOf(
                                    Color.White.copy(alpha = 0.42f),
                                    Color.White.copy(alpha = 0.28f)
                                )
                            } else {
                                listOf(
                                    Color(0xFF1F2330).copy(alpha = 0.36f),
                                    Color(0xFF12141C).copy(alpha = 0.48f)
                                )
                            }
                        )
                    )
                    .border(width = 1.dp, color = rimColor, shape = menuShape)
                    // Consume taps inside the menu so they never dismiss it
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                content = content
            )
        }
    }
}

@Composable
fun FloatingGlassMenuDivider(palette: FloatingChromePalette) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .height(0.5.dp)
            .background(
                if (palette.isLight) Color.Black.copy(alpha = 0.09f)
                else Color.White.copy(alpha = 0.12f)
            )
    )
}
