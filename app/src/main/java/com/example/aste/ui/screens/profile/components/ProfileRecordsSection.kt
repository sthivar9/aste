package com.example.aste.ui.screens.profile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.ui.screens.profile.ProfileBikeColor
import com.example.aste.ui.screens.profile.ProfileCardBorder
import com.example.aste.ui.screens.profile.ProfileCardSurface
import com.example.aste.ui.screens.profile.ProfileWalkColor
import com.example.aste.utils.PersonalRecords
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatDuration
import java.util.Locale

internal data class PrCardData(
    val label: String,
    val value: String,
    val icon: ImageVector,
    val accentColor: Color,
    val session: RideSessionEntity
)

@Composable
internal fun PersonalRecordsSection(
    records: PersonalRecords,
    onTripSelected: (RideSessionEntity) -> Unit,
    onOriginCaptured: (Offset) -> Unit
) {
    val gridPrItems = remember(records) {
        buildList {
            records.longestDistance?.let {
                add(
                    PrCardData(
                        label = "Longest Distance",
                        value = String.format(Locale.US, "%.2f km", it.distanceMeters / 1000.0),
                        icon = Icons.Default.EmojiEvents,
                        accentColor = ProfileWalkColor,
                        session = it
                    )
                )
            }
            records.fastestSpeed?.let {
                add(
                    PrCardData(
                        label = "Top Speed",
                        value = "${TripAnalytics.formatSpeedValue(it.maxSpeedKmH)} km/h",
                        icon = Icons.Default.Bolt,
                        accentColor = ProfileBikeColor,
                        session = it
                    )
                )
            }
            records.bestWalkPace?.let {
                add(
                    PrCardData(
                        label = "Best Walk Pace",
                        value = TripAnalytics.formatPaceMinPerKm(it.avgSpeedKmH),
                        icon = Icons.Default.Speed,
                        accentColor = ProfileWalkColor,
                        session = it
                    )
                )
            }
            records.longestDuration?.let {
                add(
                    PrCardData(
                        label = "Longest Trip",
                        value = formatDuration(it.durationSeconds),
                        icon = Icons.Default.Timer,
                        accentColor = ProfileBikeColor,
                        session = it
                    )
                )
            }
        }
    }

    if (gridPrItems.isEmpty() && records.biggestClimb == null) return

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Personal Records")

        gridPrItems.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { item ->
                    PersonalRecordTile(
                        data = item,
                        onClick = { onTripSelected(item.session) },
                        onOriginCaptured = onOriginCaptured,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        records.biggestClimb?.let { climb ->
            BiggestClimbTile(
                session = climb,
                onClick = { onTripSelected(climb) },
                onOriginCaptured = onOriginCaptured
            )
        }
    }
}

@Composable
private fun Modifier.originCaptureClickable(
    onOriginCaptured: (Offset) -> Unit,
    onClick: () -> Unit
): Modifier {
    var tileCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return this
        .onGloballyPositioned { tileCoords = it }
        .clickable {
            tileCoords?.takeIf { it.isAttached }?.let { coords ->
                onOriginCaptured(coords.boundsInRoot().center)
            }
            onClick()
        }
}

@Composable
private fun PersonalRecordTile(
    data: PrCardData,
    onClick: () -> Unit,
    onOriginCaptured: (Offset) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(ProfileCardSurface)
            .border(1.dp, ProfileCardBorder, shape)
            .originCaptureClickable(onOriginCaptured = onOriginCaptured, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = data.icon,
                contentDescription = data.label,
                tint = data.accentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = data.session.transportMode,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = data.accentColor
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = data.value,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
            Text(
                text = data.label,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.52f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BiggestClimbTile(
    session: RideSessionEntity,
    onClick: () -> Unit,
    onOriginCaptured: (Offset) -> Unit = {}
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ProfileCardSurface)
            .border(1.dp, ProfileCardBorder, shape)
            .originCaptureClickable(onOriginCaptured = onOriginCaptured, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFFBC02D)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Terrain,
                contentDescription = "Biggest Climb",
                tint = Color(0xFF151924),
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Biggest Climb",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = session.transportMode,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = ProfileBikeColor
            )
        }
        Text(
            text = String.format(Locale.US, "%.0f m", session.elevationGainMeters),
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = ProfileBikeColor
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White
    )
}
