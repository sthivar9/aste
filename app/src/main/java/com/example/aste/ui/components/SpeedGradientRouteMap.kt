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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.aste.utils.EnrichedTrackPoint
import com.example.aste.utils.SpeedRange
import com.example.aste.utils.TripAnalytics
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
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.maps.plugin.attribution.attribution
import com.mapbox.maps.plugin.compass.compass
import com.mapbox.maps.plugin.logo.logo
import com.mapbox.maps.plugin.scalebar.scalebar

private const val ROUTE_SOURCE_ID = "analytics-route-source"
private const val ROUTE_CASING_LAYER_ID = "analytics-route-casing-layer"
private const val ROUTE_LINE_LAYER_ID = "analytics-route-line-layer"

private const val START_POINT_SOURCE_ID = "analytics-start-source"
private const val START_POINT_LAYER_ID = "analytics-start-layer"

private const val END_POINT_SOURCE_ID = "analytics-end-source"
private const val END_POINT_LAYER_ID = "analytics-end-layer"
private const val FINISH_ICON_ID = "analytics-finish-checkered-icon"

private const val SCRUB_POINT_SOURCE_ID = "analytics-scrub-source"
private const val SCRUB_POINT_LAYER_ID = "analytics-scrub-layer"

private const val MAX_GRADIENT_STOPS = 60

@Composable
fun SpeedGradientRouteMap(
    points: List<EnrichedTrackPoint>,
    speedRange: SpeedRange,
    styleUri: String = Style.DARK,
    selectedPointIndex: Int? = null,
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

    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            val mid = routeGeoPoints[routeGeoPoints.size / 2]
            center(mid)
            zoom(14.0)
        }
    }

    // Fit full route neatly within the visible map area (respecting header & bottom sheet).
    LaunchedEffect(routeGeoPoints, fitTrigger, topPaddingPx, bottomPaddingPx) {
        if (routeGeoPoints.size >= 2) {
            val camera = mapViewportState.cameraForCoordinates(
                coordinates = routeGeoPoints,
                coordinatesPadding = EdgeInsets(topPaddingPx, 96.0, bottomPaddingPx, 96.0)
            )
            mapViewportState.flyTo(
                cameraOptions = camera,
                animationOptions = MapAnimationOptions.mapAnimationOptions {
                    duration(650)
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
            } catch (_: Throwable) {
            }
        }

        // Render route GeoJSON LineLayer with continuous Green -> Yellow -> Orange -> Red gradient
        MapEffect(routeGeoPoints, gradientStops, styleUri) { mapView ->
            mapView.mapboxMap.getStyle { style ->
                try {
                    listOf(
                        SCRUB_POINT_LAYER_ID,
                        END_POINT_LAYER_ID,
                        START_POINT_LAYER_ID,
                        ROUTE_LINE_LAYER_ID,
                        ROUTE_CASING_LAYER_ID
                    ).forEach { if (style.styleLayerExists(it)) style.removeStyleLayer(it) }

                    listOf(
                        SCRUB_POINT_SOURCE_ID,
                        END_POINT_SOURCE_ID,
                        START_POINT_SOURCE_ID,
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

                        // Subtle dark casing keeps route legible on both Satellite and Light maps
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

                    // Live scrub marker updated smoothly when dragging across charts
                    val initialScrubFeatures = buildScrubFeatures(points, selectedPointIndex)
                    style.addSource(
                        geoJsonSource(SCRUB_POINT_SOURCE_ID) {
                            featureCollection(initialScrubFeatures)
                        }
                    )
                    val scrubColor = selectedPointIndex
                        ?.let { points.getOrNull(it) }
                        ?.let {
                            TripAnalytics.computeSpeedColorArgb(
                                TripAnalytics.normalizeSpeed(it.effectiveSpeedKmH, speedRange)
                            )
                        }
                        ?: TripAnalytics.COLOR_YELLOW

                    style.addLayer(
                        circleLayer(SCRUB_POINT_LAYER_ID, SCRUB_POINT_SOURCE_ID) {
                            circleRadius(9.0)
                            circleColor(scrubColor)
                            circleStrokeColor(0xFFFFFFFF.toInt())
                            circleStrokeWidth(3.0)
                        }
                    )
                } catch (_: Throwable) {
                }
            }
        }

        // Lightweight scrub marker update
        MapEffect(selectedPointIndex, points, speedRange) { mapView ->
            mapView.mapboxMap.getStyle { style ->
                try {
                    val source = style.getSourceAs<GeoJsonSource>(SCRUB_POINT_SOURCE_ID)
                    source?.featureCollection(buildScrubFeatures(points, selectedPointIndex))

                    val scrubLayer = style.getLayerAs<CircleLayer>(SCRUB_POINT_LAYER_ID)
                    val activePoint = selectedPointIndex?.let { points.getOrNull(it) }
                    if (activePoint != null && scrubLayer != null) {
                        val color = TripAnalytics.computeSpeedColorArgb(
                            TripAnalytics.normalizeSpeed(activePoint.effectiveSpeedKmH, speedRange)
                        )
                        scrubLayer.circleColor(color)
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }
}

private fun buildScrubFeatures(
    points: List<EnrichedTrackPoint>,
    selectedIndex: Int?
): FeatureCollection {
    val active = selectedIndex?.let { points.getOrNull(it) }
    return if (active != null) {
        FeatureCollection.fromFeature(
            Feature.fromGeometry(Point.fromLngLat(active.point.longitude, active.point.latitude))
        )
    } else {
        FeatureCollection.fromFeatures(emptyList())
    }
}

/**
 * Generates a circular checkered finish-flag bitmap for the route end pin.
 */
private fun createCheckeredFlagBitmap(sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val radius = sizePx / 2f
    val borderWidth = sizePx * 0.09f
    val innerRadius = radius - borderWidth

    // White outer border
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    }
    canvas.drawCircle(radius, radius, radius, borderPaint)

    // Clip to inner circle and draw checkerboard
    val clipPath = Path().apply {
        addCircle(radius, radius, innerRadius, Path.Direction.CW)
    }
    canvas.save()
    canvas.clipPath(clipPath)

    val cells = 4
    val cellSize = (innerRadius * 2f) / cells
    val startX = radius - innerRadius
    val startY = radius - innerRadius
    val blackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
    }
    val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
    }

    for (row in 0 until cells) {
        for (col in 0 until cells) {
            val paint = if ((row + col) % 2 == 0) blackPaint else whitePaint
            val left = startX + col * cellSize
            val top = startY + row * cellSize
            canvas.drawRect(left, top, left + cellSize, top + cellSize, paint)
        }
    }
    canvas.restore()
    return bitmap
}

/**
 * Generates strictly increasing (lineProgress, colorArgb) stops along the route
 * so Mapbox lineGradient renders a smooth Green -> Yellow -> Orange -> Red ramp.
 */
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
