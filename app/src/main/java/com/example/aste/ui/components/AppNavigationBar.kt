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
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.HazeMaterials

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
    val navShape = RoundedCornerShape(32.dp)

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .shadow(elevation = 12.dp, shape = navShape, spotColor = Color.Black)
            .clip(navShape)
            .border(
                width = 1.dp,
                color = BitChordGlassBorder,
                shape = navShape
            )
            .hazeEffect(
                state = hazeState,
                style = HazeMaterials.regular(
                    containerColor = BitChordMenuFrostDark.copy(alpha = 0.78f)
                )
            ) {
                inputScale = HazeInputScale.Fixed(0.33f) // BitChord performance downsampling optimization
            }
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavItem.entries.forEach { item ->
                val isSelected = selectedItem == item

                val pillColor by animateColorAsState(
                    targetValue = if (isSelected) BitChordSelectedPill else Color.Transparent,
                    animationSpec = tween(durationMillis = 200),
                    label = "pillColor"
                )

                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else Color.White.copy(alpha = 0.55f),
                    animationSpec = tween(durationMillis = 200),
                    label = "contentColor"
                )

                val itemShape = RoundedCornerShape(22.dp)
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
                        .padding(vertical = 10.dp),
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
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = item.title,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = contentColor
                        )
                    }
                }
            }
        }
    }
}
