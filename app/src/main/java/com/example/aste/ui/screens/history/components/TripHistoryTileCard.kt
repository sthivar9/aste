package com.example.aste.ui.screens.history.components

import android.graphics.Bitmap
import android.graphics.PointF
import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.theme.AstePalette
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.ui.theme.astePaletteFor
import com.example.aste.utils.GeoJsonRouteParser
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripPillAnalyzer
import com.example.aste.utils.TripTileBadge
import com.mapbox.maps.Style
import java.util.Date

private val ModeWalkColor = Color(0xFF10B981)
private val ModeBikeColor = Color(0xFFFF6D2C) // Bright coral-orange
private val ModeCarColor = Color(0xFF38BDF8)  // Cyan-blue

fun flatModeColor(transportMode: String): Color = when (transportMode) {
    "Bike" -> ModeBikeColor
    "Car" -> ModeCarColor
    else -> ModeWalkColor
}

/**
 * Frameless, full-width Trips row with:
 * - Seamless right-center muted Mapbox background melting via horizontal gradient fade.
 * - Compact 2-line left column: [Icon + Bold Title] and [Date/Time/Speed inline with compact badge pill].
 * - Right column floating cleanly over the faded right edge: bold tabular distance + duration/elevation.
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
    val metaLine = remember(session.startTimeMillis, session.avgSpeedKmH, session.transportMode) {
        buildString {
            append(DateFormat.format("MMM dd • hh:mm a", Date(session.startTimeMillis)).toString())
            if (session.avgSpeedKmH >= 0.5) {
                if (session.transportMode == "Walk") {
                    append(" • ${TripAnalytics.formatPaceMinPerKm(session.avgSpeedKmH)}")
                } else {
                    append(" • ${TripAnalytics.formatSpeedValue(session.avgSpeedKmH)} km/h")
                }
            }
        }
    }

    val rightDistance = remember(session.distanceMeters) {
        TripPillAnalyzer.formatRightDistance(session.distanceMeters)
    }
    val rightMeta = remember(session.durationSeconds, session.elevationGainMeters) {
        TripPillAnalyzer.formatRightMeta(session.durationSeconds, session.elevationGainMeters)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
            .background(palette.background)
            .clickable(onClick = onClick)
    ) {
        // Seamless background map aligned right-center with horizontal fade mask
        if (showRouteThumbnail) {
            SeamlessRowBackgroundMap(
                session = session,
                trackPoints = trackPoints,
                mapStyleUri = mapStyleUri,
                isLightTheme = isLightTheme,
                palette = palette,
                loadTrackPoints = loadTrackPoints,
                thumbnailLoader = thumbnailLoader,
                modifier = Modifier
                    .fillMaxWidth(0.58f)
                    .fillMaxHeight()
                    .align(Alignment.CenterEnd)
            )
        }

        // Foreground compact 2-line content
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left column: Line 1 = Icon + Bold Title, Line 2 = Metadata inline with compact badge pill
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = modeIcon,
                        contentDescription = session.transportMode,
                        tint = modeColor,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = titleText,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 17.5.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = metaLine,
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (tileBadge != null) {
                        val pillAccent = Color(tileBadge.tone.colorArgb)
                        Surface(
                            color = pillAccent.copy(alpha = if (palette.isLight) 0.12f else 0.14f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, pillAccent.copy(alpha = 0.42f)),
                            modifier = Modifier.semantics {
                                contentDescription = "Badge: ${tileBadge.label}"
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = tripBadgeIcon(tileBadge.iconKey),
                                    contentDescription = null,
                                    tint = pillAccent,
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    text = tileBadge.label,
                                    fontFamily = PlusJakartaSansFontFamily,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (palette.isLight) palette.textPrimary else pillAccent,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Right column floating cleanly over the faded right edge of the map
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = rightDistance,
                    style = TextStyle(
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 21.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = modeColor,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
                Text(
                    text = rightMeta,
                    style = TextStyle(
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textSecondary,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SeamlessRowBackgroundMap(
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
    val widthPx = (240f * density).toInt().coerceIn(220, 640)
    val heightPx = (84f * density).toInt().coerceIn(84, 240)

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
        if (loaded != null) bitmap = loaded
    }

    Box(
        modifier = modifier.semantics { contentDescription = "${session.transportMode} route preview" }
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
            if (segments.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val projected = GeoJsonRouteParser.projectSegmentsToBox(
                        segments = segments,
                        width = size.width * 0.62f,
                        height = size.height,
                        padding = 12.dp.toPx(),
                        offsetX = size.width * 0.14f
                    )
                    val screenSegs = projected.map { seg -> seg.map { PointF(it.x, it.y) } }
                    drawIntoCanvas { composeCanvas ->
                        TripThumbnailCache.drawVibrantRouteAndMarkers(
                            canvas = composeCanvas.nativeCanvas,
                            screenSegments = screenSegs,
                            transportMode = session.transportMode,
                            isLight = isLightTheme
                        )
                    }
                }
            }
        }

        // Smooth horizontal gradient fade mask: 100% bg -> transparent -> 85% bg
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to palette.background,
                        0.28f to palette.background.copy(alpha = 0.0f),
                        0.62f to palette.background.copy(alpha = 0.0f),
                        0.88f to palette.background.copy(alpha = 0.72f),
                        1.0f to palette.background.copy(alpha = 0.85f)
                    )
                )
        )
    }
}
