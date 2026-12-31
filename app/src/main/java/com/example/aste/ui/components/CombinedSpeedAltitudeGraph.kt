package com.example.aste.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.EnrichedTrackPoint
import com.example.aste.utils.TripAnalytics
import com.example.aste.utils.TripPeaks
import com.example.aste.utils.formatDuration
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.Zoom
import com.patrykandpatrick.vico.compose.cartesian.axis.Axis
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarkerVisibilityListener
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.rememberDefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.DashedShape
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Insets
import com.patrykandpatrick.vico.compose.common.component.LineComponent
import com.patrykandpatrick.vico.compose.common.component.ShapeComponent
import com.patrykandpatrick.vico.compose.common.component.TextComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import java.util.Locale
import kotlin.math.roundToInt

private val AltitudeLineColor = Color(0xFF66BB6A)
private val SpeedLineColor = Color(0xFF448AFF)
private val AxisGridColor = Color.White.copy(alpha = 0.08f)

private val TimeAxisLabelsKey = ExtraStore.Key<List<String>>()
private val DistAxisLabelsKey = ExtraStore.Key<List<String>>()
private val UseDistAxisKey = ExtraStore.Key<Boolean>()

/**
 * Vico-powered dual-axis Altitude (left, emerald) and Speed (right, blue) chart
 * with smooth gradient fills, Time/Distance X-axis toggle, interactive dashed
 * scrubber with haptic feedback, and an isolated readout header.
 */
@Composable
fun CombinedSpeedAltitudeGraph(
    points: List<EnrichedTrackPoint>,
    hasElevation: Boolean,
    peaks: TripPeaks? = null,
    selectedIndex: Int? = null,
    onScrubIndexChanged: ((Int?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var useDistanceAxis by remember { mutableStateOf(false) }
    var scrubbedIndex by remember { mutableStateOf<Int?>(null) }
    var lastHapticSampleIdx by remember { mutableIntStateOf(-1) }

    val activeIndex = (scrubbedIndex ?: selectedIndex)?.takeIf { it in points.indices }

    val drawIndices = remember(points.size) {
        TripAnalytics.downsampleIndices(points.size, maxPoints = 180)
    }
    val rawSpeeds = remember(points) { points.map { it.effectiveSpeedKmH } }
    val displaySpeeds = remember(rawSpeeds) { smoothSeries(rawSpeeds, window = 3) }
    val altitudes = remember(points) { points.map { it.point.altitudeMeters } }
    val speedSpan = remember(displaySpeeds) {
        val maxS = displaySpeeds.maxOrNull() ?: 10.0
        val minS = displaySpeeds.minOrNull() ?: 0.0
        maxS - minS
    }

    val modelProducer = remember { CartesianChartModelProducer() }

    LaunchedEffect(points, hasElevation, drawIndices, useDistanceAxis) {
        if (points.size < 2 || drawIndices.size < 2) return@LaunchedEffect
        val chartAltitudes = drawIndices.map { altitudes[it] }
        val chartSpeeds = drawIndices.map { displaySpeeds[it] }
        val timeLabels = drawIndices.map { idx -> formatDuration(points[idx].elapsedSeconds) }
        val distLabels = drawIndices.map { idx ->
            String.format(Locale.US, "%.1f", points[idx].cumulativeDistanceMeters / 1000.0)
        }
        modelProducer.runTransaction {
            if (hasElevation) {
                lineModel { series(chartAltitudes) }
            }
            lineModel { series(chartSpeeds) }
            extras { store ->
                store[TimeAxisLabelsKey] = timeLabels
                store[DistAxisLabelsKey] = distLabels
                store[UseDistAxisKey] = useDistanceAxis
            }
        }
    }

    val altitudeAreaBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                AltitudeLineColor.copy(alpha = 0.28f),
                AltitudeLineColor.copy(alpha = 0.06f),
                Color.Transparent
            )
        )
    }
    val speedAreaBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                SpeedLineColor.copy(alpha = 0.34f),
                SpeedLineColor.copy(alpha = 0.08f),
                Color.Transparent
            )
        )
    }

    val altitudeLine = LineCartesianLayer.rememberLine(
        fill = remember { LineCartesianLayer.LineFill.single(Fill(AltitudeLineColor)) },
        stroke = remember { LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp) },
        areaFill = remember { LineCartesianLayer.AreaFill.single(Fill(altitudeAreaBrush)) },
        interpolator = remember { LineCartesianLayer.Interpolator.cubic(curvature = 0.4f) }
    )
    val speedLine = LineCartesianLayer.rememberLine(
        fill = remember { LineCartesianLayer.LineFill.single(Fill(SpeedLineColor)) },
        stroke = remember { LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp) },
        areaFill = remember { LineCartesianLayer.AreaFill.single(Fill(speedAreaBrush)) },
        interpolator = remember { LineCartesianLayer.Interpolator.cubic(curvature = 0.4f) }
    )

    val altRangeProvider = remember(altitudes, hasElevation) {
        if (!hasElevation || altitudes.isEmpty()) {
            CartesianLayerRangeProvider.fixed(minY = 0.0, maxY = 100.0)
        } else {
            val nonZero = altitudes.filter { it != 0.0 }.ifEmpty { altitudes }
            val minA = nonZero.minOrNull() ?: 0.0
            val maxA = (nonZero.maxOrNull() ?: 10.0).let { if (it - minA < 2.0) minA + 10.0 else it }
            val pad = (maxA - minA) * 0.12
            CartesianLayerRangeProvider.fixed(minY = minA - pad, maxY = maxA + pad)
        }
    }
    val speedRangeProvider = remember(displaySpeeds) {
        val maxS = (displaySpeeds.maxOrNull() ?: 10.0).coerceAtLeast(1.0)
        CartesianLayerRangeProvider.fixed(minY = 0.0, maxY = maxS * 1.12)
    }

    val altitudeLayer = rememberLineCartesianLayer(
        lineProvider = LineCartesianLayer.LineProvider.series(altitudeLine),
        rangeProvider = altRangeProvider,
        verticalAxisPosition = Axis.Position.Vertical.Start
    )
    val speedLayer = rememberLineCartesianLayer(
        lineProvider = LineCartesianLayer.LineProvider.series(speedLine),
        rangeProvider = speedRangeProvider,
        verticalAxisPosition = Axis.Position.Vertical.End
    )

    val gridLine = remember {
        LineComponent(
            fill = Fill(AxisGridColor),
            thickness = 1.dp,
            shape = DashedShape(shape = RectangleShape, dashLength = 4.dp, gapLength = 4.dp)
        )
    }
    val startAxisLine = remember(hasElevation) {
        LineComponent(
            fill = Fill(if (hasElevation) AltitudeLineColor.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.14f)),
            thickness = 1.dp
        )
    }
    val endAxisLine = remember {
        LineComponent(
            fill = Fill(SpeedLineColor.copy(alpha = 0.5f)),
            thickness = 1.dp
        )
    }
    val startLabel = remember(hasElevation) {
        TextComponent(
            textStyle = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 10.sp,
                color = if (hasElevation) AltitudeLineColor.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.25f),
                fontFeatureSettings = "tnum"
            ),
            padding = Insets(end = 5.dp)
        )
    }
    val endLabel = remember {
        TextComponent(
            textStyle = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 10.sp,
                color = SpeedLineColor.copy(alpha = 0.92f),
                fontFeatureSettings = "tnum"
            ),
            padding = Insets(start = 5.dp)
        )
    }
    val bottomLabel = remember {
        TextComponent(
            textStyle = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.65f),
                fontFeatureSettings = "tnum"
            ),
            padding = Insets(top = 5.dp)
        )
    }

    val startValueFormatter = remember(hasElevation) {
        CartesianValueFormatter { _, value, _ ->
            if (hasElevation) "${value.roundToInt()}" else "--"
        }
    }
    val endValueFormatter = remember(speedSpan) {
        CartesianValueFormatter { _, value, _ ->
            if (speedSpan < 10.0) String.format(Locale.US, "%.1f", value) else "${value.roundToInt()}"
        }
    }
    val xValueFormatter = remember {
        CartesianValueFormatter { context, x, _ ->
            val useDist = context.model.extraStore.getOrNull(UseDistAxisKey) == true
            val labels = context.model.extraStore.getOrNull(
                if (useDist) DistAxisLabelsKey else TimeAxisLabelsKey
            ).orEmpty()
            labels.getOrNull(x.roundToInt()) ?: ""
        }
    }
    val xSpacing = remember(drawIndices.size) {
        (drawIndices.size / 4).coerceAtLeast(1)
    }

    val scrubberGuideline = remember {
        LineComponent(
            fill = Fill(Color.White.copy(alpha = 0.6f)),
            thickness = 1.2.dp,
            shape = DashedShape(shape = RectangleShape, dashLength = 5.dp, gapLength = 4.dp)
        )
    }

    val marker = rememberDefaultCartesianMarker(
        label = remember { TextComponent(textStyle = TextStyle(fontSize = 0.sp, color = Color.Transparent)) },
        valueFormatter = remember { DefaultCartesianMarker.ValueFormatter { _, _ -> "" } },
        indicator = { color ->
            ShapeComponent(
                fill = Fill(color),
                shape = CircleShape,
                strokeFill = Fill(Color.White),
                strokeThickness = 2.dp
            )
        },
        indicatorSize = 10.dp,
        guideline = scrubberGuideline
    )

    val markerVisibilityListener = remember(drawIndices, onScrubIndexChanged, haptics) {
        object : CartesianMarkerVisibilityListener {
            private fun handleTarget(targets: List<CartesianMarker.Target>) {
                val sampleIdx = targets.firstOrNull()?.x?.roundToInt() ?: return
                val originalIdx = drawIndices.getOrNull(sampleIdx) ?: return
                if (sampleIdx != lastHapticSampleIdx) {
                    lastHapticSampleIdx = sampleIdx
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                scrubbedIndex = originalIdx
                onScrubIndexChanged?.invoke(originalIdx)
            }

            override fun onShown(marker: CartesianMarker, targets: List<CartesianMarker.Target>) {
                handleTarget(targets)
            }

            override fun onUpdated(marker: CartesianMarker, targets: List<CartesianMarker.Target>) {
                handleTarget(targets)
            }

            override fun onHidden(marker: CartesianMarker) {
                lastHapticSampleIdx = -1
                scrubbedIndex = null
                onScrubIndexChanged?.invoke(null)
            }
        }
    }

    val startAxis = VerticalAxis.rememberStart(
        line = startAxisLine,
        label = startLabel,
        tick = null,
        guideline = gridLine,
        valueFormatter = startValueFormatter,
        itemPlacer = remember { VerticalAxis.ItemPlacer.count(count = { 5 }) }
    )
    val endAxis = VerticalAxis.rememberEnd(
        line = endAxisLine,
        label = endLabel,
        tick = null,
        guideline = null,
        valueFormatter = endValueFormatter,
        itemPlacer = remember { VerticalAxis.ItemPlacer.count(count = { 5 }) }
    )
    val bottomAxis = HorizontalAxis.rememberBottom(
        line = null,
        label = bottomLabel,
        tick = null,
        guideline = null,
        valueFormatter = xValueFormatter,
        itemPlacer = remember(xSpacing) {
            HorizontalAxis.ItemPlacer.aligned(
                spacing = { xSpacing },
                addExtremeLabelPadding = true
            )
        }
    )

    val chart = if (hasElevation) {
        rememberCartesianChart(
            altitudeLayer,
            speedLayer,
            startAxis = startAxis,
            endAxis = endAxis,
            bottomAxis = bottomAxis,
            marker = marker,
            markerVisibilityListener = markerVisibilityListener
        )
    } else {
        rememberCartesianChart(
            speedLayer,
            startAxis = startAxis,
            endAxis = endAxis,
            bottomAxis = bottomAxis,
            marker = marker,
            markerVisibilityListener = markerVisibilityListener
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        // Isolated scrub readout header so touch inspection never recomposes surrounding UI
        ChartReadoutHeader(
            hasElevation = hasElevation,
            altitudeMeters = activeIndex?.let { altitudes.getOrNull(it) },
            speedKmH = activeIndex?.let { rawSpeeds.getOrNull(it) },
            useDecimalSpeed = speedSpan < 10.0
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (points.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(185.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Insufficient GPS points for chart",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.5f)
                )
            }
        } else {
            CartesianChartHost(
                chart = chart,
                modelProducer = modelProducer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(198.dp),
                scrollState = rememberVicoScrollState(scrollEnabled = false),
                zoomState = rememberVicoZoomState(
                    zoomEnabled = false,
                    initialZoom = Zoom.Content
                ),
                animationSpec = MaterialTheme.motionScheme.slowEffectsSpec()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 28.dp, end = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val topSpeedKmH = peaks?.topSpeedIndex?.let { rawSpeeds.getOrNull(it) }?.takeIf { it > 0.0 }
                Text(
                    text = when {
                        activeIndex != null -> {
                            val pt = points[activeIndex]
                            "${formatDuration(pt.elapsedSeconds)} • ${
                                String.format(Locale.US, "%.2f km", pt.cumulativeDistanceMeters / 1000.0)
                            }"
                        }
                        topSpeedKmH != null -> {
                            String.format(Locale.US, "Top %.1f km/h • Drag to inspect", topSpeedKmH)
                        }
                        else -> "Drag chart to inspect"
                    },
                    style = TextStyle(
                        fontFamily = PlusJakartaSansFontFamily,
                        fontSize = 9.5.sp,
                        color = Color.White.copy(alpha = 0.45f),
                        fontFeatureSettings = "tnum"
                    )
                )
                Text(
                    text = if (useDistanceAxis) "Distance (km) ⇄" else "Time ⇄",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        useDistanceAxis = !useDistanceAxis
                    }
                )
            }
        }
    }
}

@Composable
private fun ChartReadoutHeader(
    hasElevation: Boolean,
    altitudeMeters: Double?,
    speedKmH: Double?,
    useDecimalSpeed: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val altHeaderText = when {
            !hasElevation -> "Altitude (no data)"
            altitudeMeters != null -> String.format(Locale.US, "Altitude: %.0f m", altitudeMeters)
            else -> "Altitude (m)"
        }
        Text(
            text = altHeaderText,
            style = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 12.sp,
                fontWeight = if (altitudeMeters != null && hasElevation) FontWeight.Bold else FontWeight.Medium,
                color = if (hasElevation) AltitudeLineColor else Color.White.copy(alpha = 0.35f),
                fontFeatureSettings = "tnum"
            )
        )

        val speedHeaderText = if (speedKmH != null) {
            if (useDecimalSpeed) {
                String.format(Locale.US, "Speed: %.1f km/h", speedKmH)
            } else {
                String.format(Locale.US, "Speed: %.0f km/h", speedKmH)
            }
        } else {
            "Speed (km/h)"
        }
        Text(
            text = speedHeaderText,
            style = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 12.sp,
                fontWeight = if (speedKmH != null) FontWeight.Bold else FontWeight.Medium,
                color = SpeedLineColor,
                fontFeatureSettings = "tnum"
            )
        )
    }
}

private fun smoothSeries(values: List<Double>, window: Int): List<Double> {
    if (values.size < 3 || window <= 1) return values
    val half = window / 2
    return List(values.size) { i ->
        val from = (i - half).coerceAtLeast(0)
        val to = (i + half).coerceAtMost(values.lastIndex)
        var sum = 0.0
        for (j in from..to) sum += values[j]
        sum / (to - from + 1)
    }
}
