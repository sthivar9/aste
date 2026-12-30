package com.example.aste.ui.screens.profile.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.ProfileActivityScope
import com.example.aste.utils.ProfileTimeFilter

/**
 * Horizontal segmented time filter (`Week | Month | All | Year`) paired with a subtle divider
 * and standalone `Active` scope toggle pill on the right.
 */
@Composable
internal fun ProfileFilterBar(
    selectedTimeFilter: ProfileTimeFilter,
    selectedScope: ProfileActivityScope,
    onTimeFilterSelected: (ProfileTimeFilter) -> Unit,
    onToggleActiveScope: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isActiveOnly = selectedScope == ProfileActivityScope.ACTIVE

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Segmented Week | Month | All | Year pill bar
        Surface(
            color = ProfilePalette.Surface,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(0.8.dp, ProfilePalette.Hairline),
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ProfileTimeFilter.entries.forEach { filter ->
                    val selected = filter == selectedTimeFilter
                    val bgColor by animateColorAsState(
                        targetValue = if (selected) ProfilePalette.Blue else Color.Transparent,
                        animationSpec = tween(durationMillis = 180),
                        label = "filterTabBg"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (selected) Color.White else ProfilePalette.TextSecondary,
                        animationSpec = tween(durationMillis = 180),
                        label = "filterTabText"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(bgColor)
                            .clickable { onTimeFilterSelected(filter) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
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
        }

        // Subtle vertical divider
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(20.dp)
                .background(ProfilePalette.Hairline)
        )

        // Standalone Active filter pill
        Surface(
            color = if (isActiveOnly) ProfilePalette.BlueSoft else ProfilePalette.Surface,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (isActiveOnly) ProfilePalette.Cyan.copy(alpha = 0.55f) else ProfilePalette.Hairline
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onToggleActiveScope)
        ) {
            Text(
                text = "Active",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 12.sp,
                fontWeight = if (isActiveOnly) FontWeight.Bold else FontWeight.Medium,
                color = if (isActiveOnly) ProfilePalette.Cyan else ProfilePalette.TextSecondary,
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.5.dp),
                maxLines = 1
            )
        }
    }
}
