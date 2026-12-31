package com.example.aste.ui.screens.profile.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.aste.ui.theme.PlusJakartaSansFontFamily
import com.example.aste.utils.DailyActivity
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.Zoom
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
import com.patrykandpatrick.vico.compose.cartesian.marker.LineCartesianLayerMarkerTarget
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

private val TrendLineBlue = Color(0xFF3B82F6)
private val TrendLabelsKey = ExtraStore.Key<List<String>>()
private val TrendPeakIndexKey = ExtraStore.Key<Int>()
private val TrendHasDataKey = ExtraStore.Key<Boolean>()

/**
 * Frameless Vico-powered Distance Trend chart styled for the `#0D1117` dark theme.
 * Renders a smooth cubic bezier line in vibrant blue with a vertical area gradient,
 * subtle horizontal dashed guideline, single-letter day labels, a floating dark pill
 * marker with a white-bordered purple dot, and smooth animated transitions across filters.
 */
@Composable
internal fun ProfileDistanceTrendChart(
    bars: List<DailyActivity>,
    animateIn: Boolean,
    countUpFraction: Float,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val totalKm = remember(bars) { bars.sumOf { it.distanceMeters } / 1000.0 }
    val hasData = remember(bars) { bars.any { it.distanceMeters > 0.0 } }
    val peakIndex = remember(bars, hasData) {
        if (hasData) bars.indices.maxByOrNull { bars[it].distanceMeters } ?: -1 else -1
    }
    val modelProducer = remember { CartesianChartModelProducer() }
    var lastHapticX by remember { mutableIntStateOf(-1) }

    LaunchedEffect(bars, animateIn) {
        if (bars.isEmpty()) return@LaunchedEffect
        val kmSeries = bars.map { if (animateIn) it.distanceMeters / 1000.0 else 0.0 }
        val labels = bars.map { it.dayLabel }
        modelProducer.runTransaction {
            lineModel { series(kmSeries) }
            extras { store ->
                store[TrendLabelsKey] = labels
                store[TrendPeakIndexKey] = peakIndex
                store[TrendHasDataKey] = hasData && animateIn
            }
        }
    }

    val animatedTotalKm = totalKm * countUpFraction
    val lineColor = TrendLineBlue
    val areaBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                TrendLineBlue.copy(alpha = 0.34f),
                TrendLineBlue.copy(alpha = 0.10f),
                Color.Transparent
            )
        )
    }

    val lineSpec = LineCartesianLayer.rememberLine(
        fill = remember { LineCartesianLayer.LineFill.single(Fill(lineColor)) },
        stroke = remember { LineCartesianLayer.LineStroke.Continuous(thickness = 2.6.dp) },
        areaFill = remember { LineCartesianLayer.AreaFill.single(Fill(areaBrush)) },
        interpolator = remember { LineCartesianLayer.Interpolator.cubic(curvature = 0.5f) }
    )

    val rangeProvider = remember {
        CartesianLayerRangeProvider.fixed(minY = 0.0)
    }

    val dashedGuideline = remember {
        LineComponent(
            fill = Fill(Color.White.copy(alpha = 0.12f)),
            thickness = 1.dp,
            shape = DashedShape(
                shape = RectangleShape,
                dashLength = 5.dp,
                gapLength = 5.dp
            )
        )
    }

    val bottomAxisLine = remember {
        LineComponent(
            fill = Fill(Color.White.copy(alpha = 0.14f)),
            thickness = 1.dp,
            shape = DashedShape(
                shape = RectangleShape,
                dashLength = 4.dp,
                gapLength = 4.dp
            )
        )
    }

    val axisLabelComponent = remember {
        TextComponent(
            textStyle = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = ProfilePalette.TextSecondary
            ),
            padding = Insets(horizontal = 2.dp, vertical = 4.dp)
        )
    }

    val xValueFormatter = remember {
        CartesianValueFormatter { context, x, _ ->
            val labels = context.model.extraStore.getOrNull(TrendLabelsKey).orEmpty()
            val idx = x.roundToInt()
            labels.getOrNull(idx) ?: ""
        }
    }

    val labelSpacing = remember(bars.size) {
        when {
            bars.size <= 8 -> 1
            bars.size <= 16 -> 2
            bars.size <= 32 -> 4
            else -> (bars.size / 7).coerceAtLeast(1)
        }
    }

    val markerLabel = remember {
        TextComponent(
            textStyle = TextStyle(
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ProfilePalette.TextPrimary,
                fontFeatureSettings = "tnum"
            ),
            padding = Insets(horizontal = 9.dp, vertical = 4.dp),
            margins = Insets(bottom = 6.dp),
            background = ShapeComponent(
                fill = Fill(ProfilePalette.SurfaceElevated),
                shape = RoundedCornerShape(999.dp),
                strokeFill = Fill(ProfilePalette.Purple.copy(alpha = 0.55f)),
                strokeThickness = 1.dp
            )
        )
    }

    val markerGuideline = remember {
        LineComponent(
            fill = Fill(ProfilePalette.Purple.copy(alpha = 0.35f)),
            thickness = 1.dp,
            shape = DashedShape(
                shape = RectangleShape,
                dashLength = 4.dp,
                gapLength = 3.dp
            )
        )
    }

    val markerValueFormatter = remember {
        DefaultCartesianMarker.ValueFormatter { _, targets ->
            val point = targets
                .filterIsInstance<LineCartesianLayerMarkerTarget>()
                .firstOrNull()
                ?.points
                ?.firstOrNull()
            val y = point?.entry?.y ?: 0.0
            String.format(Locale.US, "%.1f km", y)
        }
    }

    val marker = rememberDefaultCartesianMarker(
        label = markerLabel,
        valueFormatter = markerValueFormatter,
        labelPosition = DefaultCartesianMarker.LabelPosition.Top,
        indicator = {
            ShapeComponent(
                fill = Fill(ProfilePalette.Purple),
                shape = CircleShape,
                strokeFill = Fill(Color.White),
                strokeThickness = 2.dp
            )
        },
        indicatorSize = 11.dp,
        guideline = markerGuideline
    )

    val markerVisibilityListener = remember(haptics) {
        object : CartesianMarkerVisibilityListener {
            override fun onShown(
                marker: CartesianMarker,
                targets: List<CartesianMarker.Target>
            ) {
                val x = targets.firstOrNull()?.x?.roundToInt() ?: return
                if (x != lastHapticX) {
                    lastHapticX = x
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            override fun onUpdated(
                marker: CartesianMarker,
                targets: List<CartesianMarker.Target>
            ) {
                val x = targets.firstOrNull()?.x?.roundToInt() ?: return
                if (x != lastHapticX) {
                    lastHapticX = x
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }

            override fun onHidden(marker: CartesianMarker) {
                lastHapticX = -1
            }
        }
    }

    val chart = rememberCartesianChart(
        rememberLineCartesianLayer(
            lineProvider = LineCartesianLayer.LineProvider.series(lineSpec),
            rangeProvider = rangeProvider
        ),
        startAxis = VerticalAxis.rememberStart(
            line = null,
            label = null,
            tick = null,
            guideline = dashedGuideline,
            itemPlacer = remember { VerticalAxis.ItemPlacer.count(count = { 3 }) }
        ),
        bottomAxis = HorizontalAxis.rememberBottom(
            line = bottomAxisLine,
            label = axisLabelComponent,
            tick = null,
            guideline = null,
            valueFormatter = xValueFormatter,
            itemPlacer = remember(labelSpacing) {
                HorizontalAxis.ItemPlacer.aligned(spacing = { labelSpacing })
            }
        ),
        marker = marker,
        markerVisibilityListener = markerVisibilityListener,
        persistentMarkers = { extraStore ->
            val showPeak = extraStore.getOrNull(TrendHasDataKey) == true
            val peak = extraStore.getOrNull(TrendPeakIndexKey) ?: -1
            if (showPeak && peak >= 0) {
                marker at peak
            }
        }
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DISTANCE TREND",
                fontFamily = PlusJakartaSansFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.0.sp,
                color = ProfilePalette.TextSecondary
            )
            Text(
                text = String.format(Locale.US, "%.1f km", animatedTotalKm),
                style = TextStyle(
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = ProfilePalette.Green,
                    fontFeatureSettings = "tnum"
                )
            )
        }

        if (bars.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No activity yet",
                    fontFamily = PlusJakartaSansFontFamily,
                    fontSize = 12.sp,
                    color = ProfilePalette.TextMuted
                )
            }
        } else {
            CartesianChartHost(
                chart = chart,
                modelProducer = modelProducer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .graphicsLayer { alpha = if (animateIn) 1f else 0.3f },
                scrollState = rememberVicoScrollState(scrollEnabled = false),
                zoomState = rememberVicoZoomState(
                    zoomEnabled = false,
                    initialZoom = Zoom.Content
                ),
                animationSpec = MaterialTheme.motionScheme.slowEffectsSpec()
            )
        }
    }
}
