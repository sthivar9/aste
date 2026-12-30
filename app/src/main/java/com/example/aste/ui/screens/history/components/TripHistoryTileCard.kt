package com.example.aste.ui.screens.history.components

import android.graphics.Bitmap
import android.graphics.PointF
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.theme.AstePalette
import com.example.aste.ui.theme.astePaletteFor
import com.example.aste.utils.GeoJsonRouteParser
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripPillAnalyzer
import com.example.aste.utils.TripTileBadge
import com.mapbox.maps.Style
import java.util.Date

private val FlatWalkColor = Color(0xFF10B981)
private val FlatBikeColor = Color(0xFFFF6D00)
private val FlatCarColor = Color(0xFF38BDF8)

fun flatModeColor(transportMode: String): Color = when (transportMode) {
    "Bike" -> FlatBikeColor
    "Car" -> FlatCarColor
    else -> FlatWalkColor
}

/**
 * Redesigned Trips tile: flat, colourful, zero gradients, zero glow shadows.
 *
 * Layout:
 * - Left: Big modern Car/Bike/Walk icon + bold title, compact metadata below, optional badge pill.
 * - Center-right: Cached Mapbox Snapshotter route thumbnail (flat solid route & pins + offline fallback).
 * - Right: Mode-coloured distance, duration, and elevation climbed.
 */
@Composable
fun TripHistoryTileCard(
    session: RideSessionEntity,
    onClick: () -> Unit,
    tileBadge: TripTileBadge? = null,
    trackPoints: List<TrackPointEntity> = emptyList(),
    mapStyleUri: String = Style.DARK,
    isLightTheme: Boolean = false,
    showRouteThumbnail: Boolean = true,
    loadTrackPoints: (suspend () -> List<TrackPointEntity>)? = null,
    thumbnailLoader: (suspend (RideSessionEntity, List<TrackPointEntity>, String, Int, Int) -> Bitmap?)? = null
) {
    val palette: AstePalette = remember(isLightTheme, session.transportMode) {
        astePaletteFor(isLight = isLightTheme, transportMode = session.transportMode)
    }
    val modeColor = remember(session.transportMode) { flatModeColor(session.transportMode) }
    val modeIcon = when (session.transportMode) {
        "Bike" -> Icons.AutoMirrored.Filled.DirectionsBike
        "Car" -> Icons.Default.DirectionsCar
        else -> Icons.AutoMirrored.Filled.DirectionsWalk
    }

    val titleText = session.title?.takeIf { it.isNotBlank() } ?: "${session.transportMode} Trip"
    val metaLine = remember(session.startTimeMillis, session.avgSpeedKmH, session.transportMode, session.effortLevel) {
        buildString {
            append(DateFormat.format("MMM dd • hh:mm a", Date(session.startTimeMillis)).toString())
            if (session.avgSpeedKmH >= 0.5) {
                if (session.transportMode == "Walk") {
                    append(" • ${TripAnalytics.formatPaceMinPerKm(session.avgSpeedKmH)}")
                } else {
                    append(" • ${TripAnalytics.formatSpeedValue(session.avgSpeedKmH)} km/h")
                }
            }
            val effortLabel = when (session.effortLevel) {
                1 -> "Easy"
                2 -> "Light"
                3 -> "Steady"
                4 -> "Hard"
                5 -> "Max"
                else -> null
            }
            if (effortLabel != null) append(" • $effortLabel")
        }
    }

    val rightDistance = remember(session.distanceMeters) {
        TripPillAnalyzer.formatRightDistance(session.distanceMeters)
    }
    val rightMeta = remember(session.durationSeconds, session.elevationGainMeters) {
        TripPillAnalyzer.formatRightMeta(session.durationSeconds, session.elevationGainMeters)
    }

    val cardShape = RoundedCornerShape(18.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 94.dp)
            .clip(cardShape)
            .background(palette.surface)
            .border(width = 1.dp, color = palette.border, shape = cardShape)
            .clickable(onClick = onClick)
    ) {
        val isCompact = maxWidth < 350.dp
        val thumbWidth = if (isCompact) 72.dp else 92.dp
        val thumbHeight = 72.dp

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left zone: Big leading mode icon + bold title, compact stats, optional pill
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = session.transportMode,
                        tint = modeColor,
                        modifier = Modifier.size(if (isCompact) 24.dp else 28.dp)
                    )
                    Text(
                        text = titleText,
                        fontSize = if (isCompact) 16.sp else 18.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = metaLine,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (tileBadge != null) {
                    val pillAccent = Color(tileBadge.tone.colorArgb)
                    Surface(
                        color = pillAccent.copy(alpha = if (palette.isLight) 0.14f else 0.18f),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, pillAccent.copy(alpha = if (palette.isLight) 0.50f else 0.65f)),
                        modifier = Modifier.semantics {
                            contentDescription = "Badge: ${tileBadge.label}"
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = tripBadgeIcon(tileBadge.iconKey),
                                contentDescription = null,
                                tint = pillAccent,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = tileBadge.label,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (palette.isLight) palette.textPrimary else pillAccent,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (showRouteThumbnail) {
                Spacer(modifier = Modifier.width(8.dp))
                TripRouteThumbnail(
                    session = session,
                    trackPoints = trackPoints,
                    mapStyleUri = mapStyleUri,
                    isLightTheme = isLightTheme,
                    palette = palette,
                    loadTrackPoints = loadTrackPoints,
                    thumbnailLoader = thumbnailLoader,
                    modifier = Modifier
                        .width(thumbWidth)
                        .height(thumbHeight)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Right zone: Travelled distance, time took, elevation climbed (flat, no glow shadow)
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.widthIn(min = if (isCompact) 64.dp else 76.dp)
            ) {
                Text(
                    text = rightDistance,
                    fontSize = if (isCompact) 15.sp else 17.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = modeColor,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = rightMeta,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TripRouteThumbnail(
    session: RideSessionEntity,
    trackPoints: List<TrackPointEntity>,
    mapStyleUri: String,
    isLightTheme: Boolean,
    palette: AstePalette,
    loadTrackPoints: (suspend () -> List<TrackPointEntity>)?,
    thumbnailLoader: (suspend (RideSessionEntity, List<TrackPointEntity>, String, Int, Int) -> Bitmap?)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val thumbShape = RoundedCornerShape(12.dp)
    val widthPx = (92f * density).toInt().coerceIn(96, 280)
    val heightPx = (72f * density).toInt().coerceIn(72, 220)

    val cacheKey = remember(session.id, mapStyleUri, widthPx, heightPx) {
        TripThumbnailCache.cacheKey(session.id, mapStyleUri, widthPx, heightPx)
    }
    var bitmap by remember(cacheKey) { mutableStateOf(TripThumbnailCache.peekMemory(cacheKey)) }
    var fallbackPoints by remember(session.id) { mutableStateOf(trackPoints) }

    LaunchedEffect(cacheKey, trackPoints.size) {
        if (bitmap != null) return@LaunchedEffect
        if (thumbnailLoader != null) {
            val loaded = thumbnailLoader(session, trackPoints, mapStyleUri, widthPx, heightPx)
            if (loaded != null) bitmap = loaded
            return@LaunchedEffect
        }
        val loaded = TripThumbnailCache.loadOrCreate(
            context = context,
            session = session,
            styleUri = mapStyleUri,
            widthPx = widthPx,
            heightPx = heightPx,
            isLight = isLightTheme,
            loadTrackPoints = {
                val pts = if (trackPoints.isNotEmpty()) {
                    trackPoints
                } else {
                    loadTrackPoints?.invoke().orEmpty()
                }
                fallbackPoints = pts
                pts
            }
        )
        if (loaded != null) {
            bitmap = loaded
        }
    }

    Box(
        modifier = modifier
            .clip(thumbShape)
            .background(palette.surfaceElevated)
            .border(width = 1.dp, color = palette.border, shape = thumbShape)
            .semantics { contentDescription = "${session.transportMode} route preview" },
        contentAlignment = Alignment.Center
    ) {
        val currentBitmap = bitmap
        if (currentBitmap != null && !currentBitmap.isRecycled) {
            Image(
                bitmap = currentBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val segments = remember(session.routeGeoJson, fallbackPoints) {
                GeoJsonRouteParser.resolveRouteSegments(session.routeGeoJson, fallbackPoints)
            }
            if (segments.isEmpty()) {
                Text(
                    text = "—",
                    fontSize = 12.sp,
                    color = palette.textSecondary
                )
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val projected = GeoJsonRouteParser.projectSegmentsToBox(
                        segments = segments,
                        width = size.width,
                        height = size.height,
                        padding = 12.dp.toPx()
                    )
                    val screenSegs = projected.map { seg -> seg.map { PointF(it.x, it.y) } }
                    drawIntoCanvas { composeCanvas ->
                        TripThumbnailCache.drawFlatRouteAndPins(
                            canvas = composeCanvas.nativeCanvas,
                            screenSegments = screenSegs,
                            transportMode = session.transportMode,
                            isLight = isLightTheme
                        )
                    }
                }
            }
        }
    }
}
