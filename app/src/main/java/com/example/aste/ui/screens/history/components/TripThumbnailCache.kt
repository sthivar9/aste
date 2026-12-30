package com.example.aste.ui.screens.history.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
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
import com.mapbox.maps.Snapshotter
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
 * generator for Trips list route thumbnails.
 *
 * Uses strictly flat, solid mode colours and crisp teardrop pins (no gradients or glow halos).
 */
object TripThumbnailCache {

    private const val CACHE_DIR_NAME = "trip_route_thumbs"
    private const val MAX_DISK_FILES = 60
    private const val MAX_ROUTE_POINTS = 120
    private const val SNAPSHOT_TIMEOUT_MS = 6_000L
    private const val MAX_MEMORY_BYTES = 12 * 1024 * 1024 // 12 MB

    private val snapshotSemaphore = Semaphore(permits = 2)

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun cacheKey(sessionId: Long, styleUri: String, widthPx: Int, heightPx: Int): String {
        val styleHash = styleUri.hashCode().toUInt().toString(16)
        return "thumb_${sessionId}_${styleHash}_${widthPx}x${heightPx}"
    }

    fun peekMemory(key: String): Bitmap? = memoryCache.get(key)?.takeIf { !it.isRecycled }

    fun hasDiskCache(context: Context, key: String): Boolean {
        val file = File(cacheDir(context), "$key.png")
        return file.exists() && file.length() > 0L
    }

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

        // 1. Instant memory hit
        peekMemory(key)?.let { return it }

        val appContext = context.applicationContext
        val dir = cacheDir(appContext)
        val diskFile = File(dir, "$key.png")

        // 2. Disk hit (avoids DB + Mapbox snapshot on scroll/relaunch)
        val fromDisk = withContext(Dispatchers.IO) {
            if (diskFile.exists() && diskFile.length() > 0L) {
                BitmapFactory.decodeFile(diskFile.absolutePath)?.also { bmp ->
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

        // 3. Generate throttled static Snapshotter thumbnail
        return snapshotSemaphore.withPermit {
            // Re-check cache in case another caller finished while waiting
            peekMemory(key)?.let { return@withPermit it }

            val rawPoints = withContext(Dispatchers.IO) { loadTrackPoints() }
            val segments = GeoJsonRouteParser.resolveRouteSegments(session.routeGeoJson, rawPoints)
            val flatCoords = segments.flatten()
            if (flatCoords.size < 2) return@withPermit null

            val simplifiedSegments = segments.map { seg ->
                if (seg.size <= MAX_ROUTE_POINTS) seg
                else TripAnalytics.downsampleIndices(seg.size, MAX_ROUTE_POINTS).map { seg[it] }
            }
            val mapPoints = simplifiedSegments.flatten().map { Point.fromLngLat(it.lon, it.lat) }

            val rendered = captureFlatThumbnail(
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
                        rendered.compress(Bitmap.CompressFormat.PNG, 85, out)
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
        val prefix = "thumb_${sessionId}_"
        memoryCache.snapshot().keys.forEach { key ->
            if (key.startsWith(prefix)) memoryCache.remove(key)
        }
        val dir = cacheDir(context.applicationContext)
        dir.listFiles()?.forEach { file ->
            if (file.name.startsWith(prefix)) file.delete()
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

    private suspend fun captureFlatThumbnail(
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
                    snap.setStyleUri(styleUri)
                    val padX = (widthPx * 0.16).coerceAtLeast(18.0)
                    val padY = (heightPx * 0.20).coerceAtLeast(18.0)
                    val camera = snap.cameraForCoordinates(
                        mapPoints,
                        EdgeInsets(padY, padX, padY, padX),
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
                            drawFlatRouteAndPins(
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
     * Strictly flat, solid route stroke and crisp START/END teardrop pins (no gradients, no glow).
     */
    fun drawFlatRouteAndPins(
        canvas: Canvas,
        screenSegments: List<List<PointF>>,
        transportMode: String,
        isLight: Boolean
    ) {
        val allPts = screenSegments.flatten()
        if (allPts.isEmpty()) return

        val routeColor = when (transportMode) {
            "Walk" -> 0xFF10B981.toInt()
            "Bike" -> 0xFFFF6D00.toInt()
            "Car" -> 0xFF38BDF8.toInt()
            else -> 0xFF10B981.toInt()
        }
        val casingColor = if (isLight) Color.WHITE else 0xFF0F111A.toInt()

        val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = casingColor
            style = Paint.Style.STROKE
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = routeColor
            style = Paint.Style.STROKE
            strokeWidth = 5.5f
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

        drawFlatPin(canvas, allPts.first().x, allPts.first().y, routeColor, casingColor)
        if (allPts.size >= 2) {
            drawFlatPin(canvas, allPts.last().x, allPts.last().y, routeColor, casingColor)
        }
    }

    private fun drawFlatPin(
        canvas: Canvas,
        tipX: Float,
        tipY: Float,
        fillColor: Int,
        borderColor: Int
    ) {
        val r = 9f
        val cy = tipY - r * 1.4f
        val path = Path().apply {
            moveTo(tipX, tipY)
            cubicTo(tipX - r * 0.2f, tipY - r * 0.55f, tipX - r, cy + r * 0.35f, tipX - r, cy)
            arcTo(RectF(tipX - r, cy - r, tipX + r, cy + r), 180f, 180f, false)
            cubicTo(tipX + r, cy + r * 0.35f, tipX + r * 0.2f, tipY - r * 0.55f, tipX, tipY)
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor })
        canvas.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = borderColor
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
        )
        canvas.drawCircle(tipX, cy, r * 0.38f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    }
}
