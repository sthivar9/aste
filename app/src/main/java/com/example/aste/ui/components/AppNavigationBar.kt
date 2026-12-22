package com.example.aste.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
    modifier: Modifier = Modifier
) {
    val navShape = RoundedCornerShape(percent = 50)

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .shadow(elevation = 10.dp, shape = navShape, spotColor = Color.Black)
            .clip(navShape)
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.16f),
                shape = navShape
            )
            .hazeEffect(
                state = hazeState,
                style = HazeDefaults.style(
                    backgroundColor = BitChordMenuFrostDark.copy(alpha = 0.80f),
                    blurRadius = 22.dp
                )
            ) {
                inputScale = HazeInputScale.Fixed(0.33f) // BitChord performance downsampling optimization
            }
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavItem.entries.forEach { item ->
                val isSelected = selectedItem == item

                val pillColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White.copy(alpha = 0.20f) else Color.Transparent,
                    animationSpec = tween(durationMillis = 200),
                    label = "pillColor"
                )

                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else Color.White.copy(alpha = 0.55f),
                    animationSpec = tween(durationMillis = 200),
                    label = "contentColor"
                )

                val itemShape = RoundedCornerShape(percent = 50)
                val interactionSource = remember { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(itemShape)
                        .background(color = pillColor)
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
                            modifier = Modifier.size(20.dp)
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
