package com.example.aste.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.navigation.BottomNavItem
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

// BitChord Liquid Glass Color Constants
val BitChordMenuFrostDark = Color(0xFF1C1C1E)
val BitChordSelectedPill = Color(0xFF636366)
val BitChordGlassBorder = Color.White.copy(alpha = 0.18f)

@OptIn(ExperimentalHazeApi::class)
@Composable
fun AppNavigationBar(
    selectedItem: BottomNavItem,
    onItemSelected: (BottomNavItem) -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    isLightChrome: Boolean = false
) {
    val palette = rememberFloatingChromePalette(isLightChrome)
    val navShape = RoundedCornerShape(percent = 50)
    val itemShape = RoundedCornerShape(percent = 50)
    val entries = BottomNavItem.entries
    val selectedIndex = entries.indexOf(selectedItem).coerceAtLeast(0)

    val isCompactHeight = LocalConfiguration.current.screenHeightDp < 480

    Box(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            )
            .widthIn(max = if (isCompactHeight) 420.dp else Dp.Unspecified)
            .fillMaxWidth()
            .padding(
                horizontal = 20.dp,
                vertical = if (isCompactHeight) 4.dp else 8.dp
            )
            .shadow(elevation = 10.dp, shape = navShape, spotColor = palette.shadowColor)
            .clip(navShape)
            .border(
                width = 1.dp,
                color = palette.border,
                shape = navShape
            )
            .hazeEffect(
                state = hazeState,
                style = HazeDefaults.style(
                    backgroundColor = palette.glassSurface,
                    blurRadius = 22.dp
                )
            ) {
                inputScale = HazeInputScale.Fixed(0.33f)
            }
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth()
        ) {
            val tabWidth = maxWidth / entries.size
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "activeTabSlide"
            )

            // Apply IntrinsicSize.Min on a regular Box (never on BoxWithConstraints itself).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
            ) {
                // Single shared sliding capsule indicator
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(itemShape)
                        .background(palette.activePill)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    entries.forEach { item ->
                        val isSelected = selectedItem == item

                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) palette.contentPrimary else palette.contentSecondary,
                            animationSpec = tween(durationMillis = 180),
                            label = "contentColor"
                        )

                        val iconScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.08f else 0.94f,
                            animationSpec = spring(
                                dampingRatio = 0.65f,
                                stiffness = Spring.StiffnessMedium
                            ),
                            label = "iconScale"
                        )

                        val interactionSource = remember { MutableInteractionSource() }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(itemShape)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null
                                ) { onItemSelected(item) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.title,
                                    tint = contentColor,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .scale(iconScale)
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                                Text(
                                    text = item.title,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = contentColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
