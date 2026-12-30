package com.example.aste.ui.screens.home.components

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.theme.AstePalette
import com.example.aste.utils.GeoJsonRouteParser
import com.mapbox.maps.EdgeInsets

/**
 * Full-bleed hero map banner powered by static Mapbox [com.mapbox.maps.Snapshotter]
 * (avoiding a second live GL context inside a scrolling column), with smooth top/bottom
 * edge scrims, speed-gradient route pins, offline Canvas fallback, and overlaid gradient
 * hero distance + Completed pill.
 */
@Composable
fun TripSavedHeroMap(
    routeGeoJson: String,
    trackPoints: List<TrackPointEntity>,
    transportMode: String,
    distanceMeters: Double,
    title: String,
    mapStyleUri: String,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var snapshotBitmap by remember(routeGeoJson, trackPoints, mapStyleUri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(routeGeoJson, trackPoints, mapStyleUri, boxSize.width, boxSize.height) {
        if (boxSize.width < 64 || boxSize.height < 64) return@LaunchedEffect
        val maxSide = 1080f
        val scaleDown = minOf(1f, maxSide / boxSize.width.toFloat(), 720f / boxSize.height.toFloat())
        val reqW = (boxSize.width * scaleDown).toInt().coerceAtLeast(100)
        val reqH = (boxSize.height * scaleDown).toInt().coerceAtLeast(100)
        val edgeInsets = EdgeInsets(
            48.0 * density * scaleDown,
            48.0 * density * scaleDown,
            96.0 * density * scaleDown,
            48.0 * density * scaleDown
        )
        val bmp = TripSavedRouteRenderer.captureRouteSnapshot(
            context = context,
            routeGeoJson = routeGeoJson,
            trackPoints = trackPoints,
            transportMode = transportMode,
            styleUri = mapStyleUri,
            widthPx = reqW,
            heightPx = reqH,
            pixelRatio = 1f,
            edgeInsets = edgeInsets,
            pinScale = (density * scaleDown).coerceIn(1.2f, 2.8f),
            isLight = palette.isLight
        )
        if (bmp != null) {
            snapshotBitmap = bmp
        }
    }

    val heroDistance = remember(distanceMeters) {
        TripSavedRouteRenderer.formatHeroDistance(distanceMeters)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(316.dp)
            .background(palette.surfaceElevated)
            .onSizeChanged { boxSize = it }
            .semantics { contentDescription = "$transportMode route map showing $heroDistance" }
    ) {
        // Offline / instant Canvas route fallback
        FallbackGradientRouteCanvas(
            routeGeoJson = routeGeoJson,
            trackPoints = trackPoints,
            transportMode = transportMode,
            palette = palette,
            modifier = Modifier.fillMaxSize()
        )

        // Real Mapbox static snapshot fades in seamlessly when ready
        AnimatedVisibility(
            visible = snapshotBitmap != null,
            enter = fadeIn(animationSpec = tween(durationMillis = 320)),
            modifier = Modifier.fillMaxSize()
        ) {
            snapshotBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Subtle top fade so map melts into headline
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.background.copy(alpha = 0.72f), Color.Transparent)
                    )
                )
        )

        // Bottom vertical scrim so map melts seamlessly into screen background + keeps distance readable
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.45f to palette.background.copy(alpha = 0.68f),
                        0.82f to palette.background.copy(alpha = 0.94f),
                        1.0f to palette.background
                    )
                )
        )

        // Overlaid Hero Distance + Title + Completed pill
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = heroDistance,
                style = TextStyle(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            palette.heroDistanceStart,
                            palette.heroDistanceMid,
                            palette.heroDistanceEnd
                        )
                    ),
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-1).sp
                ),
                maxLines = 1
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = title,
                    color = palette.textSecondary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    color = palette.modeAccentSoft,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, palette.modeAccent.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "Completed",
                        color = palette.modeAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FallbackGradientRouteCanvas(
    routeGeoJson: String,
    trackPoints: List<TrackPointEntity>,
    transportMode: String,
    palette: AstePalette,
    modifier: Modifier = Modifier
) {
    val segments = remember(routeGeoJson, trackPoints) {
        GeoJsonRouteParser.resolveRouteSegments(routeGeoJson, trackPoints)
    }
    val speeds = remember(routeGeoJson, trackPoints) {
        TripSavedRouteRenderer.buildNormalizedSpeeds(routeGeoJson, trackPoints)
    }

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    palette.surfaceElevated,
                    palette.surface,
                    palette.background
                )
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        if (segments.isEmpty()) {
            Text(
                text = "Route preview unavailable",
                color = palette.textSecondary,
                fontSize = 13.sp
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val projected = GeoJsonRouteParser.projectSegmentsToBox(
                    segments = segments,
                    width = size.width,
                    height = size.height - 96.dp.toPx(),
                    padding = 44.dp.toPx(),
                    offsetY = 12.dp.toPx()
                )
                val screenSegs = projected.map { seg -> seg.map { PointF(it.x, it.y) } }
                drawIntoCanvas { composeCanvas ->
                    TripSavedRouteRenderer.drawRouteAndPinsOnCanvas(
                        canvas = composeCanvas.nativeCanvas,
                        screenSegments = screenSegs,
                        normalizedSpeeds = speeds,
                        transportMode = transportMode,
                        scale = density.coerceIn(1.2f, 2.5f) * 0.72f,
                        isLight = palette.isLight
                    )
                }
            }
        }
    }
}
