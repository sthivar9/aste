package com.example.aste.ui.screens.history.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.util.LruCache
import com.example.aste.data.db.entity.RideSessionEntity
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
import com.mapbox.maps.extension.style.layers.properties.generated.Visibility
import com.mapbox.maps.extension.style.layers.getLayer
import com.mapbox.maps.extension.style.layers.generated.LineLayer
import com.mapbox.maps.extension.style.layers.generated.BackgroundLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

/**
 * Two-tier (LRU memory + disk PNG) cache and concurrency-throttled Mapbox Snapshotter
 * generator for seamless Trips row background maps.
 *
 * Styles the dark map with muted slate roads, hides cluttered POI/street labels, and draws
 * a thicker vibrant route polyline with clean circular start/end pin markers.
 */
object TripThumbnailCache {

    private const val CACHE_DIR_NAME = "trip_route_thumbs"
    private const val CACHE_VERSION_PREFIX = "thumb_v2_"
    private const val MAX_DISK_FILES = 60
    private const val MAX_ROUTE_POINTS = 120
    private const val SNAPSHOT_TIMEOUT_MS = 6_000L
    private const val MAX_MEMORY_BYTES = 16 * 1024 * 1024 // 16 MB

    private const val ROUTE_WALK_COLOR = 0xFF10B981.toInt()
    private const val ROUTE_BIKE_COLOR = 0xFFFF6D2C.toInt() // Bright coral-orange
    private const val ROUTE_CAR_COLOR = 0xFF38BDF8.toInt()  // Cyan-blue
    private const val DARK_BG_COLOR = 0xFF0D1117.toInt()

    private val snapshotSemaphore = Semaphore(permits = 2)

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cacheKey(sessionId: Long, styleUri: String, widthPx: Int, heightPx: Int): String {
        val styleHash = styleUri.hashCode().toUInt().toString(16)
        return "${CACHE_VERSION_PREFIX}${sessionId}_${styleHash}_${widthPx}x${heightPx}"
    }

    fun peekMemory(key: String): Bitmap? = memoryCache.get(key)?.takeIf { !it.isRecycled }

    suspend fun loadOrCreate(
        context: Context,
        session: RideSessionEntity,
        styleUri: String,
        widthPx: Int,
        heightPx: Int,
        isLight: Boolean,
        loadTrackPoints: suspend () -> List<TrackPointEntity>
    ): Bitmap? {
        if (widthPx < 24 || heightPx < 24) return null
        val key = cacheKey(session.id, styleUri, widthPx, heightPx)

        peekMemory(key)?.let { return it }

        val appContext = context.applicationContext
        val dir = cacheDir(appContext)
        val diskFile = File(dir, "$key.png")

        val fromDisk = withContext(Dispatchers.IO) {
            if (diskFile.exists() && diskFile.length() > 0L) {
                BitmapFactory.decodeFile(diskFile.absolutePath)?.also {
                    diskFile.setLastModified(System.currentTimeMillis())
                }
            } else {
                null
            }
        }
        if (fromDisk != null) {
            memoryCache.put(key, fromDisk)
            return fromDisk
        }

        return snapshotSemaphore.withPermit {
            peekMemory(key)?.let { return@withPermit it }

            val rawPoints = withContext(Dispatchers.IO) { loadTrackPoints() }
            val segments = GeoJsonRouteParser.resolveRouteSegments(session.routeGeoJson, rawPoints)
            if (segments.flatten().size < 2) return@withPermit null

            val simplifiedSegments = segments.map { seg ->
                if (seg.size <= MAX_ROUTE_POINTS) seg
                else TripAnalytics.downsampleIndices(seg.size, MAX_ROUTE_POINTS).map { seg[it] }
            }
            val mapPoints = simplifiedSegments.flatten().map { Point.fromLngLat(it.lon, it.lat) }

            val rendered = captureSeamlessMap(
                context = appContext,
                mapPoints = mapPoints,
                segments = simplifiedSegments,
                transportMode = session.transportMode,
                styleUri = styleUri,
                widthPx = widthPx,
                heightPx = heightPx,
                isLight = isLight
            ) ?: return@withPermit null

            memoryCache.put(key, rendered)
            withContext(Dispatchers.IO) {
                try {
                    dir.mkdirs()
                    val tmp = File.createTempFile("tmp_thumb_", ".png", dir)
                    FileOutputStream(tmp).use { out ->
                        rendered.compress(Bitmap.CompressFormat.PNG, 88, out)
                    }
                    tmp.renameTo(diskFile)
                    pruneDiskCache(dir)
                } catch (_: Throwable) {
                }
            }
            rendered
        }
    }

    /**
     * Evicts all cached thumbnails for a deleted trip from both memory and disk.
     */
    fun evictSession(context: Context, sessionId: Long) {
        val prefixes = listOf("${CACHE_VERSION_PREFIX}${sessionId}_", "thumb_${sessionId}_")
        memoryCache.snapshot().keys.forEach { key ->
            if (prefixes.any { key.startsWith(it) }) memoryCache.remove(key)
        }
        val dir = cacheDir(context.applicationContext)
        dir.listFiles()?.forEach { file ->
            if (prefixes.any { file.name.startsWith(it) }) file.delete()
        }
    }

    private fun cacheDir(context: Context): File =
        File(context.cacheDir, CACHE_DIR_NAME)

    private fun pruneDiskCache(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".png") } ?: return
        if (files.size <= MAX_DISK_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_DISK_FILES)
            .forEach { it.delete() }
    }

    /**
     * Strips cluttered POI/street labels and softens roads to muted dark slate when using dark vector maps.
     */
    private fun applyCleanMutedStyle(style: Style, isLight: Boolean) {
        try {
            style.styleLayers.forEach { info ->
                val id = info.id
                // Hide all text/symbol clutter (POI icons, street names, place labels, transit)
                if (info.type == "symbol") {
                    style.getLayer(id)?.visibility(Visibility.NONE)
                    return@forEach
                }
                if (!isLight) {
                    if (id == "background" || id == "land") {
                        (style.getLayer(id) as? BackgroundLayer)?.backgroundColor(DARK_BG_COLOR)
                    } else if (id.contains("road", ignoreCase = true) && info.type == "line") {
                        (style.getLayer(id) as? LineLayer)?.lineColor(0xFF283242.toInt())
                    }
                }
            }
        } catch (_: Throwable) {
            // Keep default style if a specific style layer type doesn't allow runtime mutation.
        }
    }

    private suspend fun captureSeamlessMap(
        context: Context,
        mapPoints: List<Point>,
        segments: List<List<com.example.aste.utils.RouteCoord>>,
        transportMode: String,
        styleUri: String,
        widthPx: Int,
        heightPx: Int,
        isLight: Boolean
    ): Bitmap? = withTimeoutOrNull(SNAPSHOT_TIMEOUT_MS) {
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
                        .pixelRatio(1f)
                        .build()
                    val overlayOptions = SnapshotOverlayOptions(
                        showLogo = false,
                        showAttributes = false
                    )
                    val snap = Snapshotter(context, options, overlayOptions)
                    snapshotter = snap
                    snap.setStyleListener(object : SnapshotStyleListener {
                        override fun onDidFinishLoadingStyle(style: Style) {
                            applyCleanMutedStyle(style, isLight)
                        }
                    })
                    snap.setStyleUri(styleUri)

                    // Push route slightly left of the far-right distance column so text never covers the route.
                    val padLeft = (widthPx * 0.16).coerceAtLeast(24.0)
                    val padRight = (widthPx * 0.34).coerceAtLeast(52.0)
                    val padY = (heightPx * 0.22).coerceAtLeast(20.0)
                    val camera = snap.cameraForCoordinates(
                        mapPoints,
                        EdgeInsets(padY, padLeft, padY, padRight),
                        0.0,
                        0.0
                    )
                    snap.setCamera(camera)
                    snap.start(
                        overlayCallback = { overlay ->
                            val screenSegs = segments.map { seg ->
                                seg.map { coord ->
                                    val sc = overlay.screenCoordinate(Point.fromLngLat(coord.lon, coord.lat))
                                    PointF(sc.x.toFloat(), sc.y.toFloat())
                                }
                            }
                            drawVibrantRouteAndMarkers(
                                canvas = overlay.canvas,
                                screenSegments = screenSegs,
                                transportMode = transportMode,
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

    /**
     * Draws a thicker vibrant route polyline with clean circular start/end pin markers.
     */
    fun drawVibrantRouteAndMarkers(
        canvas: Canvas,
        screenSegments: List<List<PointF>>,
        transportMode: String,
        isLight: Boolean
    ) {
        val allPts = screenSegments.flatten()
        if (allPts.isEmpty()) return

        val routeColor = when (transportMode) {
            "Bike" -> ROUTE_BIKE_COLOR
            "Car" -> ROUTE_CAR_COLOR
            else -> ROUTE_WALK_COLOR
        }
        val casingColor = if (isLight) Color.argb(220, 255, 255, 255) else Color.argb(210, 13, 17, 23)

        val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = casingColor
            style = Paint.Style.STROKE
            strokeWidth = 11.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = routeColor
            style = Paint.Style.STROKE
            strokeWidth = 6.8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        screenSegments.forEach { seg ->
            if (seg.size >= 2) {
                val path = Path()
                seg.forEachIndexed { idx, pt ->
                    if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                canvas.drawPath(path, casingPaint)
                canvas.drawPath(path, routePaint)
            }
        }

        drawCircularPin(canvas, allPts.first().x, allPts.first().y, routeColor, casingColor, isEnd = false)
        if (allPts.size >= 2) {
            drawCircularPin(canvas, allPts.last().x, allPts.last().y, routeColor, casingColor, isEnd = true)
        }
    }

    private fun drawCircularPin(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        fillColor: Int,
        casingColor: Int,
        isEnd: Boolean
    ) {
        val outerR = if (isEnd) 9.5f else 8.0f
        canvas.drawCircle(cx, cy, outerR + 3.0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = casingColor })
        canvas.drawCircle(cx, cy, outerR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor })
        canvas.drawCircle(cx, cy, outerR * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    }
}
