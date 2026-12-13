package com.example.aste.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.aste.data.db.entity.TrackPointEntity
import com.mapbox.geojson.Point
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.Style
import com.mapbox.maps.extension.compose.MapEffect
import com.mapbox.maps.extension.compose.MapboxMap
import com.mapbox.maps.extension.compose.animation.viewport.rememberMapViewportState
import com.mapbox.maps.extension.compose.annotation.generated.PolylineAnnotation
import com.mapbox.maps.extension.compose.style.MapStyle
import com.mapbox.maps.plugin.scalebar.scalebar

@Composable
fun SpeedGradientRouteMap(
    points: List<TrackPointEntity>,
    modifier: Modifier = Modifier
) {
    val mapViewportState = rememberMapViewportState {
        setCameraOptions {
            if (points.isNotEmpty()) {
                val midPoint = points[points.size / 2]
                center(Point.fromLngLat(midPoint.longitude, midPoint.latitude))
                zoom(14.0)
            } else {
                center(Point.fromLngLat(-122.4194, 37.7749))
                zoom(12.0)
            }
        }
    }

    // Auto-fit camera to full route
    LaunchedEffect(points) {
        if (points.size >= 2) {
            val routePoints = points.map { Point.fromLngLat(it.longitude, it.latitude) }
            val camera = mapViewportState.cameraForCoordinates(
                coordinates = routePoints,
                coordinatesPadding = EdgeInsets(100.0, 100.0, 100.0, 100.0)
            )
            mapViewportState.flyTo(cameraOptions = camera)
        }
    }

    MapboxMap(
        modifier = modifier.fillMaxSize(),
        mapViewportState = mapViewportState,
        style = { MapStyle(Style.DARK) },
        scaleBar = {}
    ) {
        MapEffect(Unit) { mapView ->
            try {
                mapView.scalebar.enabled = false
                mapView.scalebar.updateSettings { enabled = false }
            } catch (_: Throwable) {}
        }

        // Draw Speed Gradient Color Segments
        if (points.size >= 2) {
            for (i in 0 until points.size - 1) {
                val p1 = points[i]
                val p2 = points[i + 1]

                val avgSpeed = (p1.speedKmH + p2.speedKmH) / 2.0
                val segmentColor = when {
                    avgSpeed <= 15.0 -> Color(0xFF4CAF50)  // Green: Slow
                    avgSpeed <= 35.0 -> Color(0xFFFFEB3B)  // Yellow: Medium
                    else -> Color(0xFFF44336)              // Red: High
                }

                PolylineAnnotation(
                    points = listOf(
                        Point.fromLngLat(p1.longitude, p1.latitude),
                        Point.fromLngLat(p2.longitude, p2.latitude)
                    )
                ) {
                    lineColor = segmentColor
                    lineWidth = 5.0
                }
            }
        }
    }
}
