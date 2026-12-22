package com.example.aste.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.aste.utils.EnrichedTrackPoint
import com.example.aste.utils.ReplaySample
import com.example.aste.utils.SpeedRange
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripPeaks
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.Style
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMap
import com.mapbox.maps.extension.compose.animation.viewport.rememberMapViewportState
import com.mapbox.maps.extension.compose.style.MapStyle
import com.mapbox.maps.extension.style.expressions.dsl.generated.interpolate
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.generated.CircleLayer
import com.mapbox.maps.extension.style.layers.generated.LineLayer
import com.mapbox.maps.extension.style.layers.generated.circleLayer
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.generated.symbolLayer
import com.mapbox.maps.extension.style.layers.getLayerAs
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.sources.getSourceAs
import com.mapbox.android.gestures.RotateGestureDetector
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.attribution.attribution
import com.mapbox.maps.plugin.compass.compass
import com.mapbox.maps.plugin.gestures.OnRotateListener
import com.mapbox.maps.plugin.gestures.gestures
import com.mapbox.maps.plugin.logo.logo
import com.mapbox.maps.plugin.scalebar.scalebar

private const val ROUTE_SOURCE_ID = "analytics-route-source"
private const val ROUTE_CASING_LAYER_ID = "analytics-route-casing-layer"
private const val ROUTE_LINE_LAYER_ID = "analytics-route-line-layer"

private const val REPLAY_TRAIL_SOURCE_ID = "analytics-replay-trail-source"
private const val REPLAY_TRAIL_LAYER_ID = "analytics-replay-trail-layer"

private const val START_POINT_SOURCE_ID = "analytics-start-source"
private const val START_POINT_LAYER_ID = "analytics-start-layer"

private const val END_POINT_SOURCE_ID = "analytics-end-source"
private const val END_POINT_LAYER_ID = "analytics-end-layer"
private const val FINISH_ICON_ID = "analytics-finish-checkered-icon"

private const val TOP_SPEED_SOURCE_ID = "analytics-top-speed-source"
private const val TOP_SPEED_LAYER_ID = "analytics-top-speed-layer"
private const val TOP_SPEED_ICON_ID = "analytics-top-speed-icon"

private const val PEAK_ELEV_SOURCE_ID = "analytics-peak-elev-source"
private const val PEAK_ELEV_LAYER_ID = "analytics-peak-elev-layer"
private const val PEAK_ELEV_ICON_ID = "analytics-peak-elev-icon"

private const val SCRUB_POINT_SOURCE_ID = "analytics-scrub-source"
private const val SCRUB_POINT_LAYER_ID = "analytics-scrub-layer"

private const val MAX_GRADIENT_STOPS = 60

@Composable
fun SpeedGradientRouteMap(
    points: List<EnrichedTrackPoint>,
    speedRange: SpeedRange,
    styleUri: String = Style.DARK,
    selectedPointIndex: Int? = null,
    peaks: TripPeaks? = null,
    replaySample: ReplaySample? = null,
    followReplayCamera: Boolean = false,
    isAlignedToTravelDirection: Boolean = false,
    onManualRotate: () -> Unit = {},
    onBearingChanged: (Double) -> Unit = {},
    fitTrigger: Int = 0,
    topPaddingPx: Double = 220.0,
    bottomPaddingPx: Double = 120.0,
    modifier: Modifier = Modifier
) {
    if (points.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF141622)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Insufficient GPS points recorded",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
        return
    }

    val routeGeoPoints = remember(points) {
        points.map { Point.fromLngLat(it.point.longitude, it.point.latitude) }
    }

    val gradientStops = remember(points, speedRange) {
        buildGradientStops(points, speedRange)
    }

    val finishFlagBitmap = remember { createCheckeredFlagBitmap(sizePx = 56) }
    val topSpeedBitmap = remember { createTopSpeedBadgeBitmap(sizePx = 52) }
    val peakElevBitmap = remember { createPeakElevationBadgeBitmap(sizePx = 52) }

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            val mid = routeGeoPoints[routeGeoPoints.size / 2]
            center(mid)
            zoom(14.0)
        }
    }

    val currentBearing = mapViewportState.cameraState?.bearing ?: 0.0
    var smoothedReplayBearing by remember { mutableDoubleStateOf(currentBearing) }

    LaunchedEffect(currentBearing) {
        onBearingChanged(currentBearing)
    }

    // Align camera bearing smoothly along shortest arc (keeping active dot centered).
    LaunchedEffect(isAlignedToTravelDirection, routeGeoPoints) {
        if (routeGeoPoints.size >= 2) {
            val rawTarget = if (isAlignedToTravelDirection) {
                TripAnalytics.computeRouteDirectionBearing(points, replaySample)
            } else {
                0.0
            }
            val startBearing = mapViewportState.cameraState?.bearing ?: currentBearing
            val shortestTarget = startBearing + TripAnalytics.shortestAngleDeltaDegrees(startBearing, rawTarget)
            smoothedReplayBearing = ((shortestTarget % 360.0) + 360.0) % 360.0

            val builder = CameraOptions.Builder()
                .bearing(shortestTarget)
            if (replaySample != null) {
                builder
                    .center(Point.fromLngLat(replaySample.longitude, replaySample.latitude))
                    .padding(EdgeInsets(topPaddingPx, 0.0, bottomPaddingPx, 0.0))
            }
            mapViewportState.flyTo(
                cameraOptions = builder.build(),
                animationOptions = MapAnimationOptions.mapAnimationOptions {
                    duration(650)
                }
            )
        }
    }

    // Fit full route neatly within the visible map area (respecting header & bottom sheet).
    LaunchedEffect(routeGeoPoints, fitTrigger, topPaddingPx, bottomPaddingPx) {
        if (routeGeoPoints.size >= 2) {
            val rawTarget = if (isAlignedToTravelDirection) {
                TripAnalytics.computeRouteDirectionBearing(points, replaySample)
            } else {
                0.0
            }
            val baseCamera = mapViewportState.cameraForCoordinates(
                coordinates = routeGeoPoints,
                coordinatesPadding = EdgeInsets(topPaddingPx, 96.0, bottomPaddingPx, 96.0)
            )
            val startBearing = mapViewportState.cameraState?.bearing ?: currentBearing
            val shortestTarget = startBearing + TripAnalytics.shortestAngleDeltaDegrees(startBearing, rawTarget)
            val camera = baseCamera.toBuilder()
                .bearing(shortestTarget)
                .build()
            mapViewportState.flyTo(
                cameraOptions = camera,
                animationOptions = MapAnimationOptions.mapAnimationOptions {
                    duration(700)
                }
            )
        } else if (routeGeoPoints.size == 1) {
            mapViewportState.flyTo(
                cameraOptions = CameraOptions.Builder()
                    .center(routeGeoPoints.first())
                    .zoom(15.5)
                    .padding(EdgeInsets(topPaddingPx, 0.0, bottomPaddingPx, 0.0))
                    .build()
            )
        }
    }

    // Keep replay dot centered in the visible map area with smooth damped heading rotation.
    LaunchedEffect(replaySample, followReplayCamera, isAlignedToTravelDirection) {
        if (replaySample != null && (followReplayCamera || isAlignedToTravelDirection)) {
            val builder = CameraOptions.Builder()
            if (followReplayCamera) {
                builder
                    .center(Point.fromLngLat(replaySample.longitude, replaySample.latitude))
                    .padding(EdgeInsets(topPaddingPx, 0.0, bottomPaddingPx, 0.0))
            }
            if (isAlignedToTravelDirection) {
                val targetBearing = TripAnalytics.computeRouteDirectionBearing(points, replaySample)
                smoothedReplayBearing = TripAnalytics.smoothBearingDegrees(
                    current = smoothedReplayBearing,
                    target = targetBearing,
                    alpha = 0.12
                )
                builder.bearing(smoothedReplayBearing)
            }
            mapViewportState.easeTo(
                cameraOptions = builder.build(),
                animationOptions = MapAnimationOptions.mapAnimationOptions {
                    duration(140)
                }
            )
        }
    }

    MapboxMap(
        modifier = modifier.fillMaxSize(),
        mapViewportState = mapViewportState,
        style = { MapStyle(styleUri) },
        scaleBar = {},
        compass = {}
    ) {
        MapEffect(Unit) { mapView ->
            try {
                mapView.scalebar.enabled = false
                mapView.compass.enabled = false
                mapView.logo.updateSettings { enabled = true }
                mapView.attribution.updateSettings { enabled = true }
                mapView.gestures.addOnRotateListener(object : OnRotateListener {
                    override fun onRotateBegin(detector: RotateGestureDetector) {
                        onManualRotate()
                    }

                    override fun onRotate(detector: RotateGestureDetector) {}
                    override fun onRotateEnd(detector: RotateGestureDetector) {}
                })
            } catch (_: Throwable) {
            }
        }

        // Render route GeoJSON LineLayer with continuous Green -> Yellow -> Orange -> Red gradient
        MapEffect(routeGeoPoints, gradientStops, peaks, styleUri) { mapView ->
            mapView.mapboxMap.getStyle { style ->
                try {
                    listOf(
                        SCRUB_POINT_LAYER_ID,
                        PEAK_ELEV_LAYER_ID,
                        TOP_SPEED_LAYER_ID,
                        END_POINT_LAYER_ID,
                        START_POINT_LAYER_ID,
                        REPLAY_TRAIL_LAYER_ID,
                        ROUTE_LINE_LAYER_ID,
                        ROUTE_CASING_LAYER_ID
                    ).forEach { if (style.styleLayerExists(it)) style.removeStyleLayer(it) }

                    listOf(
                        SCRUB_POINT_SOURCE_ID,
                        PEAK_ELEV_SOURCE_ID,
                        TOP_SPEED_SOURCE_ID,
                        END_POINT_SOURCE_ID,
                        START_POINT_SOURCE_ID,
                        REPLAY_TRAIL_SOURCE_ID,
                        ROUTE_SOURCE_ID
                    ).forEach { if (style.styleSourceExists(it)) style.removeStyleSource(it) }

                    if (routeGeoPoints.size >= 2) {
                        val lineFeature = Feature.fromGeometry(LineString.fromLngLats(routeGeoPoints))
                        style.addSource(
                            geoJsonSource(ROUTE_SOURCE_ID) {
                                feature(lineFeature)
                                lineMetrics(true)
                            }
                        )

                        style.addLayer(
                            lineLayer(ROUTE_CASING_LAYER_ID, ROUTE_SOURCE_ID) {
                                lineColor(0x99000000.toInt())
                                lineWidth(8.5)
                                lineCap(LineCap.ROUND)
                                lineJoin(LineJoin.ROUND)
                            }
                        )

                        style.addLayer(
                            lineLayer(ROUTE_LINE_LAYER_ID, ROUTE_SOURCE_ID) {
                                lineWidth(5.5)
                                lineCap(LineCap.ROUND)
                                lineJoin(LineJoin.ROUND)
                                lineOpacity(if (replaySample != null) 0.28 else 1.0)
                                lineGradient(
                                    interpolate {
                                        linear()
                                        lineProgress()
                                        gradientStops.forEach { (progress, colorArgb) ->
                                            stop {
                                                literal(progress)
                                                color(colorArgb)
                                            }
                                        }
                                    }
                                )
                            }
                        )

                        // Replay progressive traveled trail layer (empty when not replaying)
                        style.addSource(
                            geoJsonSource(REPLAY_TRAIL_SOURCE_ID) {
                                featureCollection(buildReplayTrailFeatures(routeGeoPoints, replaySample))
                            }
                        )
                        style.addLayer(
                            lineLayer(REPLAY_TRAIL_LAYER_ID, REPLAY_TRAIL_SOURCE_ID) {
                                lineColor(TripAnalytics.COLOR_GREEN)
                                lineWidth(6.2)
                                lineCap(LineCap.ROUND)
                                lineJoin(LineJoin.ROUND)
                            }
                        )
                    }

                    // Start marker (green circle with crisp white border)
                    style.addSource(
                        geoJsonSource(START_POINT_SOURCE_ID) {
                            feature(Feature.fromGeometry(routeGeoPoints.first()))
                        }
                    )
                    style.addLayer(
                        circleLayer(START_POINT_LAYER_ID, START_POINT_SOURCE_ID) {
                            circleRadius(7.5)
                            circleColor(TripAnalytics.COLOR_GREEN)
                            circleStrokeColor(0xFFFFFFFF.toInt())
                            circleStrokeWidth(2.8)
                        }
                    )

                    // End marker (circular checkered finish flag badge)
                    if (routeGeoPoints.size >= 2) {
                        if (style.getStyleImage(FINISH_ICON_ID) == null) {
                            style.addImage(FINISH_ICON_ID, finishFlagBitmap)
                        }
                        style.addSource(
                            geoJsonSource(END_POINT_SOURCE_ID) {
                                feature(Feature.fromGeometry(routeGeoPoints.last()))
                            }
                        )
                        style.addLayer(
                            symbolLayer(END_POINT_LAYER_ID, END_POINT_SOURCE_ID) {
                                iconImage(FINISH_ICON_ID)
                                iconAllowOverlap(true)
                                iconIgnorePlacement(true)
                                iconSize(0.75)
                            }
                        )
                    }

                    // Top Speed badge marker
                    val topSpeedPt = peaks?.topSpeedIndex?.let { routeGeoPoints.getOrNull(it) }
                    if (topSpeedPt != null) {
                        if (style.getStyleImage(TOP_SPEED_ICON_ID) == null) {
                            style.addImage(TOP_SPEED_ICON_ID, topSpeedBitmap)
                        }
                        style.addSource(
                            geoJsonSource(TOP_SPEED_SOURCE_ID) {
                                feature(Feature.fromGeometry(topSpeedPt))
                            }
                        )
                        style.addLayer(
                            symbolLayer(TOP_SPEED_LAYER_ID, TOP_SPEED_SOURCE_ID) {
                                iconImage(TOP_SPEED_ICON_ID)
                                iconAllowOverlap(true)
                                iconIgnorePlacement(true)
                                iconSize(0.70)
                            }
                        )
                    }

                    // Highest Elevation badge marker
                    val peakElevPt = peaks?.highestElevationIndex?.let { routeGeoPoints.getOrNull(it) }
                    if (peakElevPt != null) {
                        if (style.getStyleImage(PEAK_ELEV_ICON_ID) == null) {
                            style.addImage(PEAK_ELEV_ICON_ID, peakElevBitmap)
                        }
                        style.addSource(
                            geoJsonSource(PEAK_ELEV_SOURCE_ID) {
                                feature(Feature.fromGeometry(peakElevPt))
                            }
                        )
                        style.addLayer(
                            symbolLayer(PEAK_ELEV_LAYER_ID, PEAK_ELEV_SOURCE_ID) {
                                iconImage(PEAK_ELEV_ICON_ID)
                                iconAllowOverlap(true)
                                iconIgnorePlacement(true)
                                iconSize(0.68)
                            }
                        )
                    }

                    // Live scrub / replay marker
                    style.addSource(
                        geoJsonSource(SCRUB_POINT_SOURCE_ID) {
                            featureCollection(buildActiveMarkerFeatures(points, selectedPointIndex, replaySample))
                        }
                    )
                    val initialColor = activeMarkerColor(points, selectedPointIndex, replaySample, speedRange)
                    style.addLayer(
                        circleLayer(SCRUB_POINT_LAYER_ID, SCRUB_POINT_SOURCE_ID) {
                            circleRadius(9.5)
                            circleColor(initialColor)
                            circleStrokeColor(0xFFFFFFFF.toInt())
                            circleStrokeWidth(3.0)
                        }
                    )
                } catch (_: Throwable) {
                }
            }
        }

        // Fast lightweight updates during chart scrubbing or 60fps replay playback
        MapEffect(selectedPointIndex, replaySample, routeGeoPoints, speedRange) { mapView ->
            mapView.mapboxMap.getStyle { style ->
                try {
                    style.getSourceAs<GeoJsonSource>(SCRUB_POINT_SOURCE_ID)
                        ?.featureCollection(buildActiveMarkerFeatures(points, selectedPointIndex, replaySample))

                    style.getLayerAs<CircleLayer>(SCRUB_POINT_LAYER_ID)
                        ?.circleColor(activeMarkerColor(points, selectedPointIndex, replaySample, speedRange))

                    val routeLayer = style.getLayerAs<LineLayer>(ROUTE_LINE_LAYER_ID)
                    routeLayer?.lineOpacity(if (replaySample != null) 0.28 else 1.0)

                    val trailSource = style.getSourceAs<GeoJsonSource>(REPLAY_TRAIL_SOURCE_ID)
                    trailSource?.featureCollection(buildReplayTrailFeatures(routeGeoPoints, replaySample))

                    if (replaySample != null) {
                        val trailColor = TripAnalytics.computeSpeedColorArgb(
                            TripAnalytics.normalizeSpeed(replaySample.speedKmH, speedRange)
                        )
                        style.getLayerAs<LineLayer>(REPLAY_TRAIL_LAYER_ID)?.lineColor(trailColor)
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }
}

private fun activeMarkerColor(
    points: List<EnrichedTrackPoint>,
    selectedIndex: Int?,
    replaySample: ReplaySample?,
    speedRange: SpeedRange
): Int {
    val spd = replaySample?.speedKmH
        ?: selectedIndex?.let { points.getOrNull(it)?.effectiveSpeedKmH }
        ?: return TripAnalytics.COLOR_YELLOW
    return TripAnalytics.computeSpeedColorArgb(TripAnalytics.normalizeSpeed(spd, speedRange))
}

private fun buildActiveMarkerFeatures(
    points: List<EnrichedTrackPoint>,
    selectedIndex: Int?,
    replaySample: ReplaySample?
): FeatureCollection {
    if (replaySample != null) {
        return FeatureCollection.fromFeature(
            Feature.fromGeometry(Point.fromLngLat(replaySample.longitude, replaySample.latitude))
        )
    }
    val active = selectedIndex?.let { points.getOrNull(it) }
    return if (active != null) {
        FeatureCollection.fromFeature(
            Feature.fromGeometry(Point.fromLngLat(active.point.longitude, active.point.latitude))
        )
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }
}

private fun buildReplayTrailFeatures(
    routeGeoPoints: List<Point>,
    replaySample: ReplaySample?
): FeatureCollection {
    if (replaySample == null || routeGeoPoints.size < 2) {
        return FeatureCollection.fromFeatures(emptyList())
    }
    val endIdx = replaySample.nearestIndex.coerceIn(0, routeGeoPoints.lastIndex)
    val prefix = routeGeoPoints.subList(0, endIdx + 1).toMutableList()
    val currentPt = Point.fromLngLat(replaySample.longitude, replaySample.latitude)
    if (prefix.lastOrNull() != currentPt) prefix.add(currentPt)
    if (prefix.size < 2) return FeatureCollection.fromFeatures(emptyList())
    return FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(prefix)))
}

private fun createCheckeredFlagBitmap(sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val radius = sizePx / 2f
    val borderWidth = sizePx * 0.09f
    val innerRadius = radius - borderWidth

    canvas.drawCircle(radius, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    })

    val clipPath = Path().apply { addCircle(radius, radius, innerRadius, Path.Direction.CW) }
    canvas.save()
    canvas.clipPath(clipPath)

    val cells = 4
    val cellSize = (innerRadius * 2f) / cells
    val startX = radius - innerRadius
    val startY = radius - innerRadius
    val blackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }

    for (row in 0 until cells) {
        for (col in 0 until cells) {
            val left = startX + col * cellSize
            val top = startY + row * cellSize
            canvas.drawRect(left, top, left + cellSize, top + cellSize, if ((row + col) % 2 == 0) blackPaint else whitePaint)
        }
    }
    canvas.restore()
    return bitmap
}

private fun createTopSpeedBadgeBitmap(sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val r = sizePx / 2f

    canvas.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
    canvas.drawCircle(r, r, r * 0.86f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF5722.toInt() })

    val bolt = Path().apply {
        moveTo(sizePx * 0.56f, sizePx * 0.20f)
        lineTo(sizePx * 0.31f, sizePx * 0.54f)
        lineTo(sizePx * 0.49f, sizePx * 0.54f)
        lineTo(sizePx * 0.44f, sizePx * 0.80f)
        lineTo(sizePx * 0.69f, sizePx * 0.46f)
        lineTo(sizePx * 0.51f, sizePx * 0.46f)
        close()
    }
    canvas.drawPath(bolt, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
    return bitmap
}

private fun createPeakElevationBadgeBitmap(sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val r = sizePx / 2f

    canvas.drawCircle(r, r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
    canvas.drawCircle(r, r, r * 0.86f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF00C853.toInt() })

    val mountain = Path().apply {
        moveTo(sizePx * 0.50f, sizePx * 0.26f)
        lineTo(sizePx * 0.75f, sizePx * 0.68f)
        lineTo(sizePx * 0.25f, sizePx * 0.68f)
        close()
    }
    canvas.drawPath(mountain, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
    return bitmap
}

private fun buildGradientStops(
    points: List<EnrichedTrackPoint>,
    speedRange: SpeedRange
): List<Pair<Double, Int>> {
    if (points.size < 2) {
        return listOf(0.0 to TripAnalytics.COLOR_GREEN, 1.0 to TripAnalytics.COLOR_GREEN)
    }

    val totalDist = points.last().cumulativeDistanceMeters
    val stride = ((points.size - 1) / MAX_GRADIENT_STOPS).coerceAtLeast(1)

    val stops = mutableListOf<Pair<Double, Int>>()
    var lastProgress = -1.0

    fun addStop(rawProgress: Double, speedKmH: Double) {
        val progress = rawProgress.coerceIn(0.0, 1.0)
        if (progress <= lastProgress + 0.0005 && stops.isNotEmpty()) return
        val normalized = TripAnalytics.normalizeSpeed(speedKmH, speedRange)
        val color = TripAnalytics.computeSpeedColorArgb(normalized)
        stops.add(progress to color)
        lastProgress = progress
    }

    for (i in points.indices step stride) {
        val pt = points[i]
        val progress = if (totalDist > 0.0) {
            pt.cumulativeDistanceMeters / totalDist
        } else {
            i.toDouble() / (points.size - 1).toDouble()
        }
        addStop(progress, pt.effectiveSpeedKmH)
    }

    val lastPt = points.last()
    val lastColor = TripAnalytics.computeSpeedColorArgb(
        TripAnalytics.normalizeSpeed(lastPt.effectiveSpeedKmH, speedRange)
    )
    if (stops.isEmpty()) {
        stops.add(0.0 to lastColor)
        stops.add(1.0 to lastColor)
    } else if (stops.last().first < 0.999) {
        stops.add(1.0 to lastColor)
    } else {
        stops[stops.lastIndex] = 1.0 to lastColor
    }

    if (stops.size == 1) {
        return listOf(0.0 to stops.first().second, 1.0 to stops.first().second)
    }
    return stops
}
