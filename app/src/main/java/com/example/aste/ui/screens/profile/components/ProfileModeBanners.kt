package com.example.aste.ui.screens.profile.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.R
import com.example.aste.ui.screens.profile.ProfileBikeColor
import com.example.aste.ui.screens.profile.ProfileCarColor
import com.example.aste.ui.screens.profile.ProfileWalkColor
import com.example.aste.utils.ModeSummary
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.formatTotalDuration
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Strongly-typed visual metadata for each transport mode banner card.
 */
internal enum class TransportModeVisual(
    val modeName: String,
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val tintBg: Color,
    val bannerRes: Int,
    val bannerAlignment: BiasAlignment
) {
    WALK(
        modeName = "Walk",
        title = "Walking",
        icon = Icons.AutoMirrored.Filled.DirectionsWalk,
        accent = ProfileWalkColor,
        tintBg = Color(0xFF10241B),
        bannerRes = R.drawable.trip_card_walk,
        bannerAlignment = BiasAlignment(0f, -0.30f)
    ),
    BIKE(
        modeName = "Bike",
        title = "Biking",
        icon = Icons.AutoMirrored.Filled.DirectionsBike,
        accent = ProfileBikeColor,
        tintBg = Color(0xFF1F1912),
        bannerRes = R.drawable.trip_card_bike,
        bannerAlignment = BiasAlignment(0f, -0.05f)
    ),
    CAR(
        modeName = "Car",
        title = "Driving",
        icon = Icons.Default.DirectionsCar,
        accent = ProfileCarColor,
        tintBg = Color(0xFF111D29),
        bannerRes = R.drawable.trip_card_car,
        bannerAlignment = BiasAlignment(0f, 0.68f)
    );

    companion object {
        fun fromModeName(mode: String): TransportModeVisual =
            entries.firstOrNull { it.modeName == mode } ?: WALK
    }
}

@Composable
internal fun ModeBannerGrid(breakdown: List<ModeSummary>) {
    val totalDist = breakdown.sumOf { it.distanceMeters }
    // Ensure all 3 modes exist and put the highest-distance mode in the featured top slot.
    val byMode = breakdown.associateBy { it.mode }
    val allModes = TransportModeVisual.entries.map { visual ->
        byMode[visual.modeName] ?: ModeSummary(
            mode = visual.modeName,
            count = 0,
            distanceMeters = 0.0,
            durationSeconds = 0L,
            avgSpeedKmH = 0.0
        )
    }.sortedByDescending { it.distanceMeters }

    val featured = allModes.first()
    val secondary = allModes.drop(1)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FeaturedModeBannerCard(
            summary = featured,
            totalDistMeters = totalDist
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            secondary.forEach { summary ->
                SecondaryModeBannerCard(
                    summary = summary,
                    totalDistMeters = totalDist,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FeaturedModeBannerCard(
    summary: ModeSummary,
    totalDistMeters: Double
) {
    val visual = TransportModeVisual.fromModeName(summary.mode)
    val shape = RoundedCornerShape(18.dp)
    val pct = if (totalDistMeters > 0.0 && summary.distanceMeters > 0.0) {
        ((summary.distanceMeters / totalDistMeters) * 100.0).roundToInt()
    } else {
        0
    }
    val metaLine = buildString {
        append("${summary.count} trip${if (summary.count != 1) "s" else ""}")
        append(" • ${formatTotalDuration(summary.durationSeconds)}")
        if (summary.avgSpeedKmH >= 0.5) {
            if (summary.mode == "Walk") {
                append(" • ${TripAnalytics.formatPaceMinPerKm(summary.avgSpeedKmH)}")
            } else {
                append(" • ${TripAnalytics.formatSpeedValue(summary.avgSpeedKmH)} km/h")
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(118.dp)
            .clip(shape)
            .background(visual.tintBg)
    ) {
        Image(
            painter = painterResource(id = visual.bannerRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = visual.bannerAlignment,
            alpha = 0.52f,
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .fillMaxHeight()
                .align(Alignment.CenterEnd)
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to visual.tintBg,
                        0.32f to visual.tintBg,
                        0.56f to visual.tintBg.copy(alpha = 0.78f),
                        0.82f to visual.tintBg.copy(alpha = 0.34f),
                        1.0f to visual.tintBg.copy(alpha = 0.28f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = visual.title,
                    tint = visual.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (pct > 0) "${visual.title} • $pct%" else visual.title,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = visual.accent
                )
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = String.format(Locale.US, "%.1f", summary.distanceMeters / 1000.0),
                    fontSize = 32.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "km",
                    fontSize = 14.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Text(
                text = metaLine,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(1.dp, visual.accent.copy(alpha = 0.16f), shape)
        )
    }
}

@Composable
private fun SecondaryModeBannerCard(
    summary: ModeSummary,
    totalDistMeters: Double,
    modifier: Modifier = Modifier
) {
    val visual = TransportModeVisual.fromModeName(summary.mode)
    val shape = RoundedCornerShape(16.dp)
    val pct = if (totalDistMeters > 0.0 && summary.distanceMeters > 0.0) {
        ((summary.distanceMeters / totalDistMeters) * 100.0).roundToInt()
    } else {
        0
    }
    val metaLine = "${summary.count} trip${if (summary.count != 1) "s" else ""} • ${formatTotalDuration(summary.durationSeconds)}"

    Box(
        modifier = modifier
            .height(98.dp)
            .clip(shape)
            .background(visual.tintBg)
    ) {
        Image(
            painter = painterResource(id = visual.bannerRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = visual.bannerAlignment,
            alpha = 0.48f,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to visual.tintBg.copy(alpha = 0.96f),
                        0.45f to visual.tintBg.copy(alpha = 0.78f),
                        1.0f to visual.tintBg.copy(alpha = 0.34f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = visual.icon,
                    contentDescription = visual.title,
                    tint = visual.accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (pct > 0) "${visual.title} • $pct%" else visual.title,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = visual.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = String.format(Locale.US, "%.1f km", summary.distanceMeters / 1000.0),
                fontSize = 20.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
            Text(
                text = metaLine,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = Color.White.copy(alpha = 0.70f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(1.dp, visual.accent.copy(alpha = 0.16f), shape)
        )
    }
}
