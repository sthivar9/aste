package com.example.aste.ui.screens.home.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.utils.GeoJsonRouteParser
import com.example.aste.utils.TripAnalytics
import com.mapbox.geojson.Point
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.MapSnapshotOptions
import com.mapbox.maps.Size
import com.mapbox.maps.SnapshotOverlayOptions
import com.mapbox.maps.SnapshotStyleListener
import com.mapbox.maps.Snapshotter
import com.mapbox.maps.Style
import com.mapbox.maps.extension.style.layers.generated.BackgroundLayer
import com.mapbox.maps.extension.style.layers.generated.FillLayer
import com.mapbox.maps.extension.style.layers.generated.LineLayer
import com.mapbox.maps.extension.style.layers.getLayer
import com.mapbox.maps.extension.style.layers.properties.generated.Visibility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Shared route-overlay rendering and Mapbox Snapshotter helpers used by both
 * [TripSavedHeroMap] and the upgraded 1080×1350 PNG summary card exporter.
 */
object TripSavedRouteRenderer {

    const val HERO_COLOR_CYAN = 0xFF29B6F6.toInt()
    const val HERO_COLOR_GREEN = 0xFF00E676.toInt()
    const val HERO_COLOR_YELLOW = 0xFFFFEA00.toInt()
    const val HERO_COLOR_ORANGE = 0xFFFF9100.toInt()
    const val HERO_COLOR_RED = 0xFFFF1744.toInt()

    // Smooth hero gradient stops (cyan -> warm orange -> coral-red)
    private const val GRADIENT_START_CYAN = 0xFF22D3EE.toInt()
    private const val GRADIENT_MID_ORANGE = 0xFFFF8A2B.toInt()
    private const val GRADIENT_END_CORAL = 0xFFFF4757.toInt()

    // Rich dark navy-slate map palette
    private const val MAP_DARK_BG = 0xFF0D1420.toInt()
    private const val MAP_DARK_WATER = 0xFF0F2430.toInt()
    private const val MAP_DARK_PARK = 0xFF132620.toInt()
    private const val MAP_DARK_BUILDING = 0xFF151E2C.toInt()
    private const val MAP_DARK_ROAD = 0xFF253244.toInt()
    private const val MAP_DARK_ROAD_MAJOR = 0xFF334358.toInt()

    private const val SNAPSHOT_TIMEOUT_MS = 8_000L

    fun formatHeroDistance(distanceMeters: Double): String {
        val safe = distanceMeters.coerceAtLeast(0.0)
        return if (safe >= 1000.0) {
            String.format(Locale.US, "%.2f km", safe / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", safe)
        }
    }

    /**
     * Smooth Cyan -> Green -> Yellow -> Orange -> Red speed-gradient stop.
     */
    fun computeHeroSpeedColorArgb(t: Double): Int {
        val clamped = t.coerceIn(0.0, 1.0)
        return when {
            clamped <= 0.25 -> lerpArgb(HERO_COLOR_CYAN, HERO_COLOR_GREEN, clamped / 0.25)
            clamped <= 0.50 -> lerpArgb(HERO_COLOR_GREEN, HERO_COLOR_YELLOW, (clamped - 0.25) / 0.25)
            clamped <= 0.75 -> lerpArgb(HERO_COLOR_YELLOW, HERO_COLOR_ORANGE, (clamped - 0.50) / 0.25)
            else -> lerpArgb(HERO_COLOR_ORANGE, HERO_COLOR_RED, (clamped - 0.75) / 0.25)
        }
    }

    /**
     * Smooth Cyan -> Orange -> Coral-Red route progression gradient for the Trip Complete hero map.
     */
    fun computeHeroRouteGradientColorArgb(t: Double): Int {
        val clamped = t.coerceIn(0.0, 1.0)
        return when {
            clamped <= 0.52 -> lerpArgb(GRADIENT_START_CYAN, GRADIENT_MID_ORANGE, clamped / 0.52)
            else -> lerpArgb(GRADIENT_MID_ORANGE, GRADIENT_END_CORAL, (clamped - 0.52) / 0.48)
        }
    }

    private fun lerpArgb(startArgb: Int, endArgb: Int, fraction: Double): Int {
        val f = fraction.coerceIn(0.0, 1.0)
        val r = (((startArgb shr 16) and 0xFF) * (1.0 - f) + ((endArgb shr 16) and 0xFF) * f).roundToInt().coerceIn(0, 255)
        val g = (((startArgb shr 8) and 0xFF) * (1.0 - f) + ((endArgb shr 8) and 0xFF) * f).roundToInt().coerceIn(0, 255)
        val b = ((startArgb and 0xFF) * (1.0 - f) + (endArgb and 0xFF) * f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun buildNormalizedSpeeds(
        routeGeoJson: String,
        trackPoints: List<TrackPointEntity>
    ): List<Double> {
        if (trackPoints.size >= 2) {
            val (enriched, isDerived) = TripAnalytics.enrichTrackPoints(trackPoints)
            val range = TripAnalytics.computeRelativeSpeedRange(enriched, isDerived)
            return enriched.map { TripAnalytics.normalizeSpeed(it.effectiveSpeedKmH, range) }
        }
        val pts = GeoJsonRouteParser.parseSegments(routeGeoJson).flatten()
        if (pts.size <= 1) return listOf(0.0)
        return List(pts.size) { idx -> idx.toDouble() / (pts.size - 1).toDouble() }
    }

    /**
     * Hides cluttered POI icons and street/place labels, and tints dark vector styles
     * into a rich dark navy-slate palette with subtle muted green parks and waterways.
     */
    private fun applyHeroMapStyle(style: Style, isLight: Boolean) {
        try {
            style.styleLayers.forEach { info ->
                val id = info.id
                // Hide street names, POI markers, transit icons, and place labels
                if (info.type == "symbol") {
                    style.getLayer(id)?.visibility(Visibility.NONE)
                    return@forEach
                }
                if (!isLight) {
                    val lower = id.lowercase(Locale.US)
                    when {
                        lower == "background" || lower == "land" -> {
                            (style.getLayer(id) as? BackgroundLayer)?.backgroundColor(MAP_DARK_BG)
                            (style.getLayer(id) as? FillLayer)?.fillColor(MAP_DARK_BG)
                        }
                        lower.contains("water") && info.type == "fill" -> {
                            (style.getLayer(id) as? FillLayer)?.fillColor(MAP_DARK_WATER)
                        }
                        (lower.contains("park") || lower.contains("landuse") || lower.contains("forest") ||
                            lower.contains("grass") || lower.contains("green") || lower.contains("pitch")) &&
                            info.type == "fill" -> {
                            (style.getLayer(id) as? FillLayer)?.fillColor(MAP_DARK_PARK)
                        }
                        lower.contains("building") && info.type == "fill" -> {
                            (style.getLayer(id) as? FillLayer)?.fillColor(MAP_DARK_BUILDING)
                        }
                        (lower.contains("road") || lower.contains("street") || lower.contains("highway") ||
                            lower.contains("motorway") || lower.contains("bridge") || lower.contains("tunnel")) &&
                            info.type == "line" -> {
                            val isMajor = lower.contains("motorway") || lower.contains("trunk") ||
                                lower.contains("primary") || lower.contains("secondary")
                            (style.getLayer(id) as? LineLayer)?.lineColor(
                                if (isMajor) MAP_DARK_ROAD_MAJOR else MAP_DARK_ROAD
                            )
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Preserve default style cleanly if a custom style disallows runtime mutation.
        }
    }

    /**
     * Captures a static Mapbox bitmap with the smooth cyan-to-orange-to-coral route, START teardrop
     * pin + pill, and END teardrop pin + white glowing mode badge + checkered finish flag drawn directly
     * on the [SnapshotOverlay] canvas. Returns null cleanly on timeout, offline, or < 2 points.
     */
    suspend fun captureRouteSnapshot(
        context: Context,
        routeGeoJson: String,
        trackPoints: List<TrackPointEntity>,
        transportMode: String,
        styleUri: String,
        widthPx: Int,
        heightPx: Int,
        pixelRatio: Float,
        edgeInsets: EdgeInsets,
        pinScale: Float = 1f,
        isLight: Boolean = false,
        showMapAttribution: Boolean = true
    ): Bitmap? {
        val segments = GeoJsonRouteParser.resolveRouteSegments(routeGeoJson, trackPoints)
        val allCoords = segments.flatten()
        if (allCoords.size < 2 || widthPx <= 0 || heightPx <= 0) return null

        val normalizedSpeeds = buildNormalizedSpeeds(routeGeoJson, trackPoints)
        val routePoints = allCoords.map { Point.fromLngLat(it.lon, it.lat) }

        return withTimeoutOrNull(SNAPSHOT_TIMEOUT_MS) {
            withContext(Dispatchers.Main.immediate) {
                suspendCancellableCoroutine { cont ->
                    var snapshotter: Snapshotter? = null
                    var finished = false
                    fun cleanup() {
                        try {
                            snapshotter?.cancel()
                            snapshotter?.destroy()
                        } catch (_: Throwable) {
                        }
                        snapshotter = null
                    }
                    try {
                        val options = MapSnapshotOptions.Builder()
                            .size(Size(widthPx.toFloat(), heightPx.toFloat()))
                            .pixelRatio(pixelRatio.coerceIn(1f, 3f))
                            .build()
                        val overlayOptions = SnapshotOverlayOptions(
                            showLogo = showMapAttribution,
                            showAttributes = showMapAttribution
                        )
                        val snap = Snapshotter(context.applicationContext, options, overlayOptions)
                        snapshotter = snap
                        snap.setStyleListener(object : SnapshotStyleListener {
                            override fun onDidFinishLoadingStyle(style: Style) {
                                applyHeroMapStyle(style, isLight)
                            }
                        })
                        snap.setStyleUri(styleUri)
                        val camera = snap.cameraForCoordinates(routePoints, edgeInsets, 0.0, 0.0)
                        snap.setCamera(camera)

                        snap.start(
                            overlayCallback = { overlay ->
                                val screenSegments = segments.map { seg ->
                                    seg.map { coord ->
                                        val sc = overlay.screenCoordinate(Point.fromLngLat(coord.lon, coord.lat))
                                        PointF(sc.x.toFloat(), sc.y.toFloat())
                                    }
                                }
                                drawRouteAndPinsOnCanvas(
                                    canvas = overlay.canvas,
                                    screenSegments = screenSegments,
                                    normalizedSpeeds = normalizedSpeeds,
                                    transportMode = transportMode,
                                    scale = pinScale * pixelRatio.coerceIn(1f, 2f),
                                    isLight = isLight
                                )
                            },
                            resultCallback = { bitmap, _ ->
                                if (!finished && cont.isActive) {
                                    finished = true
                                    cleanup()
                                    cont.resume(bitmap)
                                }
                            }
                        )
                    } catch (_: Throwable) {
                        if (!finished && cont.isActive) {
                            finished = true
                            cleanup()
                            cont.resume(null)
                        }
                    }

                    cont.invokeOnCancellation {
                        if (!finished) {
                            finished = true
                            cleanup()
                        }
                    }
                }
            }
        }
    }

    /**
     * Draws casing, smooth cyan -> orange -> coral-red route polyline, blue START teardrop + pill,
     * and mode-accent END teardrop + softly glowing white mode badge + checkered flag onto [canvas].
     */
    fun drawRouteAndPinsOnCanvas(
        canvas: Canvas,
        screenSegments: List<List<PointF>>,
        normalizedSpeeds: List<Double>,
        transportMode: String,
        scale: Float,
        isLight: Boolean
    ) {
        val allPts = screenSegments.flatten()
        if (allPts.isEmpty()) return

        val strokeWidth = (6.2f * scale).coerceAtLeast(3.2f)
        val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) Color.argb(140, 255, 255, 255) else Color.argb(170, 10, 14, 22)
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth + (4.2f * scale)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        // Draw route casing first
        screenSegments.forEach { seg ->
            if (seg.size >= 2) {
                val path = Path()
                seg.forEachIndexed { idx, pt ->
                    if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                canvas.drawPath(path, casingPaint)
            }
        }

        // Draw smooth cyan -> orange -> coral-red progression polyline
        val totalDrawableSegments = screenSegments.sumOf { (it.size - 1).coerceAtLeast(0) }.coerceAtLeast(1)
        val segPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        var drawnIdx = 0
        screenSegments.forEach { seg ->
            for (i in 0 until seg.size - 1) {
                val a = seg[i]
                val b = seg[i + 1]
                val progress = drawnIdx.toDouble() / totalDrawableSegments.toDouble()
                segPaint.color = computeHeroRouteGradientColorArgb(progress)
                canvas.drawLine(a.x, a.y, b.x, b.y, segPaint)
                drawnIdx++
            }
        }

        val modeColor = when (transportMode) {
            "Walk" -> 0xFF10B981.toInt()
            "Bike" -> 0xFFFF6D2C.toInt()
            "Car" -> 0xFF38BDF8.toInt()
            else -> 0xFFFF6D2C.toInt()
        }

        val start = allPts.first()
        val end = allPts.last()

        // START teardrop pin + dark rounded "START" pill below
        drawTeardropPin(
            canvas = canvas,
            tipX = start.x,
            tipY = start.y,
            radius = 11.5f * scale,
            pinColor = GRADIENT_START_CYAN
        )
        drawStartPill(
            canvas = canvas,
            centerX = start.x,
            topY = start.y + (5f * scale),
            scale = scale,
            isLight = isLight
        )

        // END marker: small checkered finish flag + softer multi-ring glow + crisp white mode badge
        if (allPts.size >= 2) {
            drawCheckeredFlag(
                canvas = canvas,
                anchorX = end.x + (12f * scale),
                anchorY = end.y - (6f * scale),
                scale = scale
            )
            // Softer feathered radial halo around the finish marker
            canvas.drawCircle(
                end.x,
                end.y,
                26f * scale,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = modeColor
                    alpha = 26
                }
            )
            canvas.drawCircle(
                end.x,
                end.y,
                20f * scale,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = modeColor
                    alpha = 48
                }
            )
            canvas.drawCircle(
                end.x,
                end.y,
                16f * scale,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = modeColor
                    alpha = 72
                }
            )

            val whiteCircle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawCircle(end.x, end.y, 13.5f * scale, whiteCircle)

            val innerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = modeColor
                style = Paint.Style.STROKE
                this.strokeWidth = 2f * scale
            }
            canvas.drawCircle(end.x, end.y, 13.5f * scale, innerRing)

            drawModeGlyph(canvas, end.x, end.y, 7f * scale, transportMode, modeColor)
            drawTeardropPin(
                canvas = canvas,
                tipX = end.x,
                tipY = end.y - (11f * scale),
                radius = 9f * scale,
                pinColor = GRADIENT_END_CORAL
            )
        }
    }

    private fun drawTeardropPin(
        canvas: Canvas,
        tipX: Float,
        tipY: Float,
        radius: Float,
        pinColor: Int
    ) {
        val cy = tipY - radius * 1.45f
        val path = Path().apply {
            moveTo(tipX, tipY)
            cubicTo(tipX - radius * 0.2f, tipY - radius * 0.6f, tipX - radius, cy + radius * 0.4f, tipX - radius, cy)
            arcTo(RectF(tipX - radius, cy - radius, tipX + radius, cy + radius), 180f, 180f, false)
            cubicTo(tipX + radius, cy + radius * 0.4f, tipX + radius * 0.2f, tipY - radius * 0.6f, tipX, tipY)
            close()
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pinColor }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = (radius * 0.2f).coerceAtLeast(2f)
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
        canvas.drawCircle(tipX, cy, radius * 0.36f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    }

    private fun drawStartPill(
        canvas: Canvas,
        centerX: Float,
        topY: Float,
        scale: Float,
        isLight: Boolean
    ) {
        val text = "START"
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) Color.rgb(15, 23, 42) else Color.WHITE
            textSize = 9.5f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
            textAlign = Paint.Align.CENTER
        }
        val textW = textPaint.measureText(text)
        val padH = 7f * scale
        val height = 16f * scale
        val rect = RectF(centerX - textW / 2f - padH, topY, centerX + textW / 2f + padH, topY + height)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) Color.argb(230, 255, 255, 255) else Color.argb(225, 15, 17, 26)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 41, 182, 246)
            style = Paint.Style.STROKE
            strokeWidth = 1f * scale
        }
        canvas.drawRoundRect(rect, height / 2f, height / 2f, bgPaint)
        canvas.drawRoundRect(rect, height / 2f, height / 2f, borderPaint)
        val baseline = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(text, centerX, baseline, textPaint)
    }

    private fun drawCheckeredFlag(
        canvas: Canvas,
        anchorX: Float,
        anchorY: Float,
        scale: Float
    ) {
        val polePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 1.8f * scale
            strokeCap = Paint.Cap.ROUND
        }
        val flagW = 14f * scale
        val flagH = 9.5f * scale
        val topX = anchorX + 5f * scale
        val topY = anchorY - 14f * scale

        canvas.drawLine(anchorX, anchorY + 2f * scale, topX, topY, polePaint)
        canvas.save()
        canvas.translate(topX, topY)
        canvas.rotate(18f)
        val cols = 4
        val rows = 3
        val cw = flagW / cols
        val ch = flagH / rows
        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 22, 32) }
        val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val p = if ((r + c) % 2 == 0) darkPaint else lightPaint
                canvas.drawRect(c * cw, r * ch, (c + 1) * cw, (r + 1) * ch, p)
            }
        }
        canvas.restore()
    }

    private fun drawModeGlyph(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        mode: String,
        color: Int
    ) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = (r * 0.24f).coerceAtLeast(1.8f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        when (mode) {
            "Bike" -> {
                val wr = r * 0.42f
                canvas.drawCircle(cx - r * 0.55f, cy + r * 0.2f, wr, p)
                canvas.drawCircle(cx + r * 0.55f, cy + r * 0.2f, wr, p)
                canvas.drawLine(cx - r * 0.55f, cy + r * 0.2f, cx - r * 0.05f, cy - r * 0.45f, p)
                canvas.drawLine(cx - r * 0.05f, cy - r * 0.45f, cx + r * 0.55f, cy + r * 0.2f, p)
            }
            "Car" -> {
                val body = RectF(cx - r * 0.85f, cy - r * 0.05f, cx + r * 0.85f, cy + r * 0.45f)
                canvas.drawRoundRect(body, r * 0.15f, r * 0.15f, p)
                val roof = Path().apply {
                    moveTo(cx - r * 0.5f, cy - r * 0.05f)
                    lineTo(cx - r * 0.28f, cy - r * 0.5f)
                    lineTo(cx + r * 0.28f, cy - r * 0.5f)
                    lineTo(cx + r * 0.5f, cy - r * 0.05f)
                }
                canvas.drawPath(roof, p)
            }
            else -> {
                // Walk dot + stride
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy - r * 0.55f, r * 0.24f, p)
                p.style = Paint.Style.STROKE
                canvas.drawLine(cx, cy - r * 0.25f, cx, cy + r * 0.22f, p)
                canvas.drawLine(cx, cy + r * 0.22f, cx - r * 0.35f, cy + r * 0.72f, p)
                canvas.drawLine(cx, cy + r * 0.22f, cx + r * 0.35f, cy + r * 0.72f, p)
            }
        }
    }
}
