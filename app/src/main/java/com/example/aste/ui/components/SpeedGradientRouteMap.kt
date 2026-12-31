package com.example.aste.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.example.aste.utils.EnrichedTrackPoint
import com.example.aste.utils.ReplaySample
import com.example.aste.utils.SpeedRange
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripPeaks
import com.mapbox.android.gestures.RotateGestureDetector
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.MapView
import com.mapbox.maps.Style
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMap
import com.mapbox.maps.extension.compose.animation.viewport.rememberMapViewportState
import com.mapbox.maps.extension.compose.style.MapStyle
import com.mapbox.maps.extension.style.expressions.dsl.generated.get
import com.mapbox.maps.extension.style.expressions.dsl.generated.interpolate
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.generated.CircleLayer
import com.mapbox.maps.extension.style.layers.generated.LineLayer
import com.mapbox.maps.extension.style.layers.generated.SymbolLayer
import com.mapbox.maps.extension.style.layers.generated.circleLayer
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.generated.symbolLayer
import com.mapbox.maps.extension.style.layers.getLayerAs
import com.mapbox.maps.extension.style.layers.properties.generated.IconRotationAlignment
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.sources.getSourceAs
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

private const val REPLAY_ARROW_SOURCE_ID = "analytics-replay-arrow-source"
private const val REPLAY_ARROW_LAYER_ID = "analytics-replay-arrow-layer"
private const val REPLAY_ARROW_ICON_ID = "analytics-replay-arrow-icon"

private const val MAX_GRADIENT_STOPS = 60
private const val PROP_COLOR = "color"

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
    modifier: Modifier = Modifier,
    isLightTheme: Boolean = false,
    smoothedHeadingDegrees: Double = 0.0
) {
    val bgColor = if (isLightTheme) Color(0xFFF6F8FA) else Color(0xFF0D1117)
    val secondaryText = if (isLightTheme) Color(0xFF64748B) else Color(0xFF8B949E)

    if (points.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Insufficient GPS points recorded",
                style = MaterialTheme.typography.bodySmall,
                color = secondaryText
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
    // Pre-colored per-segment GeoJSON features so traveled segments lock in their true speed color forever.
    val precoloredSegments = remember(routeGeoPoints, points, speedRange) {
        buildPrecoloredSegments(routeGeoPoints, points, speedRange)
    }

    val finishFlagBitmap = remember { createCheckeredFlagBitmap(sizePx = 56) }
    val topSpeedBitmap = remember { createTopSpeedBadgeBitmap(sizePx = 52) }
    val peakElevBitmap = remember { createPeakElevationBadgeBitmap(sizePx = 52) }
    val arrowPuckBitmap = remember { createArrowPuckBitmap(sizePx = 68) }

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            val mid = routeGeoPoints[routeGeoPoints.size / 2]
            center(mid)
            zoom(14.0)
        }
    }

    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var isStyleReady by remember(styleUri) { mutableStateOf(false) }
    val curtainAlpha by animateFloatAsState(
        targetValue = if (isStyleReady) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "mapStyleFadeCurtain"
    )

    val latestOnManualRotate by rememberUpdatedState(onManualRotate)
    val latestOnBearingChanged by rememberUpdatedState(onBearingChanged)
    val currentBearing = mapViewportState.cameraState?.bearing ?: 0.0

    LaunchedEffect(currentBearing) {
        latestOnBearingChanged(currentBearing)
    }

    // Smooth shortest-arc bearing alignment when user toggles Align Direction ON/OFF
    LaunchedEffect(isAlignedToTravelDirection, routeGeoPoints) {
        if (routeGeoPoints.size >= 2) {
            val rawTarget = if (isAlignedToTravelDirection) {
                replaySample?.bearingDegrees
                    ?: smoothedHeadingDegrees.takeIf { replaySample != null }
                    ?: TripAnalytics.computeRouteDirectionBearing(points, replaySample)
            } else {
                0.0
            }
            val startBearing = mapViewportState.cameraState?.bearing ?: currentBearing
            val shortestTarget = startBearing + TripAnalytics.shortestAngleDeltaDegrees(startBearing, rawTarget)

            val builder = CameraOptions.Builder().bearing(shortestTarget)
            if (replaySample != null && followReplayCamera) {
                builder
                    .center(Point.fromLngLat(replaySample.longitude, replaySample.latitude))
                    .padding(EdgeInsets(topPaddingPx, 0.0, bottomPaddingPx, 0.0))
            }
            mapViewportState.flyTo(
                cameraOptions = builder.build(),
                animationOptions = MapAnimationOptions.mapAnimationOptions { duration(420) }
            )
        }
    }

    // Fit full route neatly within the visible map area (respecting header & bottom sheet).
    LaunchedEffect(routeGeoPoints, fitTrigger, topPaddingPx, bottomPaddingPx) {
        if (followReplayCamera && replaySample != null && fitTrigger == 0) return@LaunchedEffect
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
                animationOptions = MapAnimationOptions.mapAnimationOptions { duration(520) }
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

    Box(modifier = modifier.fillMaxSize().background(bgColor)) {
        MapboxMap(
            modifier = Modifier.fillMaxSize(),
            mapViewportState = mapViewportState,
            style = { MapStyle(styleUri) },
            scaleBar = {},
            compass = {}
        ) {
            MapEffect(Unit) { mapView ->
                mapViewRef = mapView
                try {
                    mapView.scalebar.enabled = false
                    mapView.compass.enabled = false
                    mapView.logo.updateSettings { enabled = true }
                    mapView.attribution.updateSettings { enabled = true }
                    mapView.gestures.addOnRotateListener(object : OnRotateListener {
                        override fun onRotateBegin(detector: RotateGestureDetector) {
                            latestOnManualRotate()
                        }

                        override fun onRotate(detector: RotateGestureDetector) {}
                        override fun onRotateEnd(detector: RotateGestureDetector) {}
                    })
                } catch (_: Throwable) {
                }
            }

            // Build route layers once per style load / trip load
            MapEffect(routeGeoPoints, gradientStops, peaks, styleUri, isLightTheme) { mapView ->
                mapView.mapboxMap.getStyle { style ->
                    try {
                        listOf(
                            REPLAY_ARROW_LAYER_ID,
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
                            REPLAY_ARROW_SOURCE_ID,
                            SCRUB_POINT_SOURCE_ID,
                            PEAK_ELEV_SOURCE_ID,
                            TOP_SPEED_SOURCE_ID,
                            END_POINT_SOURCE_ID,
                            START_POINT_SOURCE_ID,
                            REPLAY_TRAIL_SOURCE_ID,
                            ROUTE_SOURCE_ID
                        ).forEach { if (style.styleSourceExists(it)) style.removeStyleSource(it) }

                        val casingColor = if (isLightTheme) 0x330F172A else 0x99000000.toInt()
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
                                    lineColor(casingColor)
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
                                    lineOpacity(if (replaySample != null) 0.24 else 1.0)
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

                            // Replay progressive trail using pre-colored segments (preserves exact speed colors!)
                            style.addSource(
                                geoJsonSource(REPLAY_TRAIL_SOURCE_ID) {
                                    featureCollection(
                                        buildColoredTrailCollection(
                                            precoloredSegments = precoloredSegments,
                                            routeGeoPoints = routeGeoPoints,
                                            points = points,
                                            speedRange = speedRange,
                                            replaySample = replaySample
                                        )
                                    )
                                }
                            )
                            style.addLayer(
                                lineLayer(REPLAY_TRAIL_LAYER_ID, REPLAY_TRAIL_SOURCE_ID) {
                                    lineColor(get(PROP_COLOR))
                                    lineWidth(6.2)
                                    lineCap(LineCap.ROUND)
                                    lineJoin(LineJoin.ROUND)
                                }
                            )
                        }

                        // Start marker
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

                        // End marker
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

                        // Top Speed marker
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

                        // Highest Elevation marker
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

                        // Chart scrub marker (circle)
                        style.addSource(
                            geoJsonSource(SCRUB_POINT_SOURCE_ID) {
                                featureCollection(buildScrubMarkerFeatures(points, selectedPointIndex, replaySample))
                            }
                        )
                        style.addLayer(
                            circleLayer(SCRUB_POINT_LAYER_ID, SCRUB_POINT_SOURCE_ID) {
                                circleRadius(9.0)
                                circleColor(activeMarkerColor(points, selectedPointIndex, speedRange))
                                circleStrokeColor(0xFFFFFFFF.toInt())
                                circleStrokeWidth(3.0)
                            }
                        )

                        // Directional arrow puck used during active replay
                        if (style.getStyleImage(REPLAY_ARROW_ICON_ID) == null) {
                            style.addImage(REPLAY_ARROW_ICON_ID, arrowPuckBitmap)
                        }
                        style.addSource(
                            geoJsonSource(REPLAY_ARROW_SOURCE_ID) {
                                featureCollection(buildReplayArrowFeatures(replaySample))
                            }
                        )
                        style.addLayer(
                            symbolLayer(REPLAY_ARROW_LAYER_ID, REPLAY_ARROW_SOURCE_ID) {
                                iconImage(REPLAY_ARROW_ICON_ID)
                                iconAllowOverlap(true)
                                iconIgnorePlacement(true)
                                iconRotationAlignment(IconRotationAlignment.MAP)
                                iconRotate(smoothedHeadingDegrees)
                                iconSize(0.68)
                            }
                        )

                        isStyleReady = true
                    } catch (_: Throwable) {
                        isStyleReady = true
                    }
                }
            }

            // Per-frame direct camera lock + per-segment trail slicing (zero stacked easeTo animations!)
            MapEffect(
                selectedPointIndex,
                replaySample,
                followReplayCamera,
                isAlignedToTravelDirection,
                smoothedHeadingDegrees,
                topPaddingPx,
                bottomPaddingPx
            ) { mapView ->
                // Lock camera dead-center immediately on every animation frame
                if (replaySample != null && (followReplayCamera || isAlignedToTravelDirection)) {
                    val camBuilder = CameraOptions.Builder()
                    if (followReplayCamera) {
                        camBuilder
                            .center(Point.fromLngLat(replaySample.longitude, replaySample.latitude))
                            .padding(EdgeInsets(topPaddingPx, 0.0, bottomPaddingPx, 0.0))
                    }
                    if (isAlignedToTravelDirection) {
                        camBuilder.bearing(smoothedHeadingDegrees)
                    }
                    mapView.mapboxMap.setCamera(camBuilder.build())
                }

                mapView.mapboxMap.getStyle { style ->
                    try {
                        style.getSourceAs<GeoJsonSource>(SCRUB_POINT_SOURCE_ID)
                            ?.featureCollection(buildScrubMarkerFeatures(points, selectedPointIndex, replaySample))

                        if (replaySample == null && selectedPointIndex != null) {
                            style.getLayerAs<CircleLayer>(SCRUB_POINT_LAYER_ID)
                                ?.circleColor(activeMarkerColor(points, selectedPointIndex, speedRange))
                        }

                        style.getSourceAs<GeoJsonSource>(REPLAY_ARROW_SOURCE_ID)
                            ?.featureCollection(buildReplayArrowFeatures(replaySample))
                        style.getLayerAs<SymbolLayer>(REPLAY_ARROW_LAYER_ID)
                            ?.iconRotate(smoothedHeadingDegrees)

                        style.getLayerAs<LineLayer>(ROUTE_LINE_LAYER_ID)
                            ?.lineOpacity(if (replaySample != null) 0.24 else 1.0)

                        style.getSourceAs<GeoJsonSource>(REPLAY_TRAIL_SOURCE_ID)
                            ?.featureCollection(
                                buildColoredTrailCollection(
                                    precoloredSegments = precoloredSegments,
                                    routeGeoPoints = routeGeoPoints,
                                    points = points,
                                    speedRange = speedRange,
                                    replaySample = replaySample
                                )
                            )
                    } catch (_: Throwable) {
                    }
                }
            }
        }

        // Theme-matched fade veil hides Mapbox's initial black frame when loading/switching styles
        if (curtainAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = curtainAlpha }
                    .background(bgColor)
            )
        }
    }
}

private fun activeMarkerColor(
    points: List<EnrichedTrackPoint>,
    selectedIndex: Int?,
    speedRange: SpeedRange
): Int {
    val spd = selectedIndex?.let { points.getOrNull(it)?.effectiveSpeedKmH }
        ?: return TripAnalytics.COLOR_YELLOW
    return TripAnalytics.computeSpeedColorArgb(TripAnalytics.normalizeSpeed(spd, speedRange))
}

private fun buildScrubMarkerFeatures(
    points: List<EnrichedTrackPoint>,
    selectedIndex: Int?,
    replaySample: ReplaySample?
): FeatureCollection {
    if (replaySample != null) return FeatureCollection.fromFeatures(emptyList())
    val active = selectedIndex?.let { points.getOrNull(it) }
    return if (active != null) {
        FeatureCollection.fromFeature(
            Feature.fromGeometry(Point.fromLngLat(active.point.longitude, active.point.latitude))
        )
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }
}

private fun buildReplayArrowFeatures(replaySample: ReplaySample?): FeatureCollection {
    return if (replaySample != null) {
        FeatureCollection.fromFeature(
            Feature.fromGeometry(Point.fromLngLat(replaySample.longitude, replaySample.latitude))
        )
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }
}

private fun buildPrecoloredSegments(
    routeGeoPoints: List<Point>,
    points: List<EnrichedTrackPoint>,
    speedRange: SpeedRange
): List<Feature> {
    if (routeGeoPoints.size < 2) return emptyList()
    val features = ArrayList<Feature>(routeGeoPoints.size - 1)
    for (i in 0 until routeGeoPoints.lastIndex) {
        val avgSpd = (points[i].effectiveSpeedKmH + points[i + 1].effectiveSpeedKmH) * 0.5
        val colorHex = TripAnalytics.argbToHexRgb(
            TripAnalytics.computeSpeedColorArgb(TripAnalytics.normalizeSpeed(avgSpd, speedRange))
        )
        val feature = Feature.fromGeometry(
            LineString.fromLngLats(listOf(routeGeoPoints[i], routeGeoPoints[i + 1]))
        )
        feature.addStringProperty(PROP_COLOR, colorHex)
        features.add(feature)
    }
    return features
}

private fun buildColoredTrailCollection(
    precoloredSegments: List<Feature>,
    routeGeoPoints: List<Point>,
    points: List<EnrichedTrackPoint>,
    speedRange: SpeedRange,
    replaySample: ReplaySample?
): FeatureCollection {
    if (replaySample == null || precoloredSegments.isEmpty() || routeGeoPoints.size < 2) {
        return FeatureCollection.fromFeatures(emptyList())
    }
    val segIdx = replaySample.segmentIndex.coerceIn(0, precoloredSegments.lastIndex)
    val result = ArrayList<Feature>(segIdx + 1)
    for (i in 0 until segIdx) {
        result.add(precoloredSegments[i])
    }
    // Dynamic head segment from bracketing point p0 to exact interpolated replay position
    val p0 = routeGeoPoints[segIdx]
    val head = Point.fromLngLat(replaySample.longitude, replaySample.latitude)
    if (p0 != head) {
        val segSpd = (points[segIdx].effectiveSpeedKmH + replaySample.speedKmH) * 0.5
        val colorHex = TripAnalytics.argbToHexRgb(
            TripAnalytics.computeSpeedColorArgb(TripAnalytics.normalizeSpeed(segSpd, speedRange))
        )
        val headFeature = Feature.fromGeometry(LineString.fromLngLats(listOf(p0, head)))
        headFeature.addStringProperty(PROP_COLOR, colorHex)
        result.add(headFeature)
    }
    return FeatureCollection.fromFeatures(result)
}

private fun createArrowPuckBitmap(sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val r = sizePx * 0.44f

    // Soft dark outer halo
    canvas.drawCircle(cx, cy, r + sizePx * 0.04f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55000000
    })
    // Crisp white outer disc
    canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    })
    // Vibrant blue inner disc
    canvas.drawCircle(cx, cy, r * 0.80f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt()
    })
    // Up-pointing directional chevron arrow (rotated by Mapbox iconRotate)
    val arrow = Path().apply {
        moveTo(cx, cy - r * 0.48f)
        lineTo(cx + r * 0.36f, cy + r * 0.34f)
        lineTo(cx, cy + r * 0.14f)
        lineTo(cx - r * 0.36f, cy + r * 0.34f)
        close()
    }
    canvas.drawPath(arrow, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    })
    return bitmap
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
