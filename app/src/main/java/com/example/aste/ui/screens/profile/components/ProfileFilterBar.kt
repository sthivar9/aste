package com.example.aste.ui.screens.profile.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileTimeFilter

/**
 * Material 3 Expressive connected [ToggleButton] time filter (`Week | Month | All | Year`)
 * paired with a subtle divider and standalone morphing `Active` scope toggle on the right.
 */
@Composable
internal fun ProfileFilterBar(
    selectedTimeFilter: ProfileTimeFilter,
    selectedScope: ProfileActivityScope,
    onTimeFilterSelected: (ProfileTimeFilter) -> Unit,
    onToggleActiveScope: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val isActiveOnly = selectedScope == ProfileActivityScope.ACTIVE
    val filters = ProfileTimeFilter.entries
    val activeToggleShapes = remember {
        ToggleButtonShapes(
            shape = CircleShape,
            pressedShape = RoundedCornerShape(10.dp),
            checkedShape = RoundedCornerShape(12.dp)
        )
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Connected Expressive ToggleButton group (Week | Month | All | Year)
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            filters.forEachIndexed { index, filter ->
                val selected = filter == selectedTimeFilter
                val shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    filters.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                }
                val textColor by animateColorAsState(
                    targetValue = if (selected) Color.White else ProfilePalette.TextSecondary,
                    animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                    label = "filterTabText"
                )
                ToggleButton(
                    checked = selected,
                    onCheckedChange = {
                        if (!selected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTimeFilterSelected(filter)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp),
                    shapes = shapes,
                    colors = ToggleButtonDefaults.colors(
                        containerColor = ProfilePalette.Surface,
                        contentColor = ProfilePalette.TextSecondary,
                        checkedContainerColor = ProfilePalette.BlueActiveTab,
                        checkedContentColor = Color.White
                    ),
                    border = if (selected) null else BorderStroke(1.dp, ProfilePalette.Border),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) {
                    Text(
                        text = filter.label,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }

        // Subtle vertical divider
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(20.dp)
                .background(ProfilePalette.Hairline)
        )

        // Standalone Active toggle with shape morphing on check/press
        ToggleButton(
            checked = isActiveOnly,
            onCheckedChange = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggleActiveScope()
            },
            modifier = Modifier.height(36.dp),
            shapes = activeToggleShapes,
            colors = ToggleButtonDefaults.colors(
                containerColor = ProfilePalette.Surface,
                contentColor = ProfilePalette.TextSecondary,
                checkedContainerColor = ProfilePalette.BlueSoft,
                checkedContentColor = ProfilePalette.Cyan
            ),
            border = BorderStroke(
                width = 1.dp,
                color = if (isActiveOnly) ProfilePalette.Cyan.copy(alpha = 0.55f) else ProfilePalette.Border
            ),
            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 0.dp)
        ) {
            Text(
                text = "Active",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 12.sp,
                fontWeight = if (isActiveOnly) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}