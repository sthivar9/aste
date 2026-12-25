package com.example.aste.ui.screens.home

import android.util.Log
import com.example.aste.utils.TripAnalytics
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Point
import com.mapbox.maps.Style
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.sources.getSourceAs

private const val TAG = "HomeLiveRouteLayer"
internal const val LIVE_ROUTE_SOURCE_ID = "home-live-route-source"
internal const val LIVE_ROUTE_CASING_LAYER_ID = "home-live-route-casing-layer"
private const val LIVE_ROUTE_LINE_LAYER_ID = "home-live-route-line-layer"

internal fun attachLiveRouteLayers(style: Style, points: List<Pair<Double, Double>>) {
    try {
        listOf(LIVE_ROUTE_LINE_LAYER_ID, LIVE_ROUTE_CASING_LAYER_ID)
            .forEach { if (style.styleLayerExists(it)) style.removeStyleLayer(it) }
        if (style.styleSourceExists(LIVE_ROUTE_SOURCE_ID)) {
            style.removeStyleSource(LIVE_ROUTE_SOURCE_ID)
        }
        style.addSource(
            geoJsonSource(LIVE_ROUTE_SOURCE_ID) {
                featureCollection(buildLiveRouteFeatures(points))
            }
        )
        style.addLayer(
            lineLayer(LIVE_ROUTE_CASING_LAYER_ID, LIVE_ROUTE_SOURCE_ID) {
                lineColor(0xAA000000.toInt())
                lineWidth(8.0)
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
            }
        )
        style.addLayer(
            lineLayer(LIVE_ROUTE_LINE_LAYER_ID, LIVE_ROUTE_SOURCE_ID) {
                lineColor(TripAnalytics.COLOR_GREEN)
                lineWidth(4.8)
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
            }
        )
    } catch (e: Exception) {
        Log.w(TAG, "Failed to attach live route layers", e)
    }
}

internal fun updateLiveRouteSource(style: Style, points: List<Pair<Double, Double>>) {
    try {
        val source = style.getSourceAs<GeoJsonSource>(LIVE_ROUTE_SOURCE_ID)
        if (source != null) {
            source.featureCollection(buildLiveRouteFeatures(points))
        } else {
            attachLiveRouteLayers(style, points)
        }
    } catch (e: Exception) {
        Log.w(TAG, "Failed to update live route GeoJSON", e)
    }
}

internal fun buildLiveRouteFeatures(points: List<Pair<Double, Double>>): FeatureCollection {
    if (points.size < 2) return FeatureCollection.fromFeatures(emptyList())
    val geoPoints = points.map { (lat, lng) -> Point.fromLngLat(lng, lat) }
    return FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(geoPoints)))
}
