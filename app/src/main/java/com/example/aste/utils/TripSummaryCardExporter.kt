package com.example.aste.utils

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object TripSummaryCardExporter {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350
    private const val CARD_MARGIN = 64f
    private const val CONTENT_PADDING = 56f
    private const val SHARED_CARDS_DIR = "shared_cards"
    private const val STALE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    fun renderSummaryCardBitmap(
        session: RideSessionEntity,
        title: String,
        isLight: Boolean,
        prCount: Int,
        achievementCount: Int,
        trackPoints: List<TrackPointEntity> = emptyList(),
        currentStreakDays: Int = 0
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgColor = if (isLight) 0xFFF6F8FB.toInt() else 0xFF0F111A.toInt()
        val cardColor = if (isLight) 0xFFFFFFFF.toInt() else 0xFF171A26.toInt()
        val routeBgColor = if (isLight) 0xFFEEF2F7.toInt() else 0xFF1F2433.toInt()
        val textPrimary = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val textSecondary = if (isLight) 0xFF475569.toInt() else 0xFF94A3B8.toInt()
        val accentColor = when (session.transportMode) {
            "Walk" -> 0xFF10B981.toInt()
            "Bike" -> 0xFFF59E0B.toInt()
            "Car" -> 0xFF3B82F6.toInt()
            else -> 0xFF10B981.toInt()
        }

        canvas.drawColor(bgColor)

        val cardRect = RectF(CARD_MARGIN, CARD_MARGIN, WIDTH - CARD_MARGIN, HEIGHT - CARD_MARGIN)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardColor }
        canvas.drawRoundRect(cardRect, 48f, 48f, cardPaint)

        val contentLeft = cardRect.left + CONTENT_PADDING
        val contentRight = cardRect.right - CONTENT_PADDING
        val contentWidth = (contentRight - contentLeft).toInt()

        // Header: Mode pill label
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(session.transportMode.uppercase(Locale.US), contentLeft, 152f, labelPaint)

        // Wrapped/ellipsized title (supports long titles, emoji, non-Latin scripts)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val safeTitle = title.ifBlank { "${session.transportMode} Trip" }
        val titleHeight = drawStaticText(
            canvas = canvas,
            text = safeTitle,
            paint = titlePaint,
            left = contentLeft,
            top = 176f,
            maxWidth = contentWidth,
            maxLines = 2
        )

        // Aspect-ratio-preserving route silhouette box
        val routeTop = (176f + titleHeight + 28f).coerceAtMost(330f)
        val routeBox = RectF(contentLeft, routeTop, contentRight, routeTop + 440f)
        val routeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = routeBgColor }
        canvas.drawRoundRect(routeBox, 32f, 32f, routeBgPaint)

        val segments = GeoJsonRouteParser.resolveRouteSegments(session.routeGeoJson, trackPoints)
        val projected = GeoJsonRouteParser.projectSegmentsToBox(
            segments = segments,
            width = routeBox.width(),
            height = routeBox.height(),
            padding = 48f,
            offsetX = routeBox.left,
            offsetY = routeBox.top
        )
        if (projected.isNotEmpty()) {
            val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                style = Paint.Style.STROKE
                strokeWidth = 10f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            projected.forEach { seg ->
                if (seg.size >= 2) {
                    val path = Path()
                    seg.forEachIndexed { idx, pt ->
                        if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                    }
                    canvas.drawPath(path, routePaint)
                }
            }
            val startPt = projected.firstOrNull()?.firstOrNull()
            val endPt = projected.lastOrNull()?.lastOrNull()
            val startPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
            val endPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textPrimary }
            startPt?.let { canvas.drawCircle(it.x, it.y, 12f, startPaint) }
            endPt?.let { canvas.drawCircle(it.x, it.y, 12f, endPaint) }
        } else {
            val emptyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 30f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("Route preview unavailable", routeBox.centerX(), routeBox.centerY() + 10f, emptyPaint)
        }

        // Hero Distance (auto-fitted so very large distances never clip)
        val distText = if (session.distanceMeters >= 1000.0) {
            String.format(Locale.US, "%.2f km", session.distanceMeters / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", session.distanceMeters.coerceAtLeast(0.0))
        }
        val heroY = routeBox.bottom + 116f
        val heroPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 96f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        drawFittedSingleLine(canvas, distText, heroPaint, contentLeft, heroY, contentWidth.toFloat(), minSize = 52f)

        // 3-column stats row computed dynamically from contentWidth
        val colWidth = contentWidth / 3f
        val statsLabelY = heroY + 84f
        val statsValueY = statsLabelY + 52f
        val statLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 26f
        }
        val statValuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val durHours = session.durationSeconds / 3600
        val durMins = (session.durationSeconds % 3600) / 60
        val durSecs = session.durationSeconds % 60
        val durText = if (durHours > 0) {
            String.format(Locale.US, "%dh %02dm", durHours, durMins)
        } else {
            String.format(Locale.US, "%dm %02ds", durMins, durSecs)
        }
        val avgLabel = if (session.transportMode == "Walk") "AVG PACE" else "AVG SPEED"
        val avgText = if (session.transportMode == "Walk" && session.avgSpeedKmH > 0.0) {
            val totalSec = Math.round(3600.0 / session.avgSpeedKmH).coerceAtLeast(0L)
            String.format(Locale.US, "%d:%02d /km", totalSec / 60L, totalSec % 60L)
        } else {
            String.format(Locale.US, "%.1f km/h", session.avgSpeedKmH.coerceAtLeast(0.0))
        }
        val climbText = String.format(Locale.US, "%.0f m", session.elevationGainMeters.coerceAtLeast(0.0))

        val stats = listOf(
            "DURATION" to durText,
            avgLabel to avgText,
            "CLIMB" to climbText
        )
        stats.forEachIndexed { idx, (label, value) ->
            val colLeft = contentLeft + idx * colWidth
            val maxColW = colWidth - 20f
            drawFittedSingleLine(canvas, label, statLabelPaint, colLeft, statsLabelY, maxColW, minSize = 20f)
            drawFittedSingleLine(canvas, value, statValuePaint, colLeft, statsValueY, maxColW, minSize = 24f)
        }

        // Badge summary line
        val badgeParts = buildList {
            if (prCount > 0) add("$prCount Personal Record${if (prCount > 1) "s" else ""}")
            if (achievementCount > 0) add("$achievementCount Achievement${if (achievementCount > 1) "s" else ""}")
            if (currentStreakDays > 0) add("$currentStreakDays-day streak")
        }
        if (badgeParts.isNotEmpty()) {
            val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                textSize = 30f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            drawStaticText(
                canvas = canvas,
                text = badgeParts.joinToString("  •  "),
                paint = badgePaint,
                left = contentLeft,
                top = statsValueY + 48f,
                maxWidth = contentWidth,
                maxLines = 2
            )
        }

        // Footer branding
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 26f
        }
        canvas.drawText("Recorded with aste", contentLeft, cardRect.bottom - 52f, footerPaint)
        return bitmap
    }

    /**
     * Renders and writes the PNG card off the main thread using a unique temp file and cleans up stale exports.
     */
    suspend fun createShareIntent(
        context: Context,
        session: RideSessionEntity,
        title: String,
        isLight: Boolean,
        prCount: Int,
        achievementCount: Int,
        trackPoints: List<TrackPointEntity>,
        currentStreakDays: Int
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            val dir = File(appContext.cacheDir, SHARED_CARDS_DIR).apply { mkdirs() }
            cleanupStaleFiles(dir)

            val bitmap = renderSummaryCardBitmap(
                session = session,
                title = title,
                isLight = isLight,
                prCount = prCount,
                achievementCount = achievementCount,
                trackPoints = trackPoints,
                currentStreakDays = currentStreakDays
            )
            val file = File.createTempFile("aste_card_${session.id}_", ".png", dir)
            try {
                FileOutputStream(file).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        throw IllegalStateException("Failed to encode PNG summary card")
                    }
                }
            } catch (e: Exception) {
                file.delete()
                throw e
            } finally {
                bitmap.recycle()
            }

            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(shareIntent, "Share Trip Summary")
        }
    }

    internal fun cleanupStaleFiles(dir: File, maxAgeMs: Long = STALE_MAX_AGE_MS, nowMs: Long = System.currentTimeMillis()) {
        dir.listFiles()?.forEach { file ->
            if (file.isFile && nowMs - file.lastModified() > maxAgeMs) {
                file.delete()
            }
        }
    }

    private fun drawStaticText(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        left: Float,
        top: Float,
        maxWidth: Int,
        maxLines: Int
    ): Int {
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxWidth.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setMaxLines(maxLines)
            .build()
        canvas.save()
        canvas.translate(left, top)
        layout.draw(canvas)
        canvas.restore()
        return layout.height
    }

    private fun drawFittedSingleLine(
        canvas: Canvas,
        text: String,
        basePaint: TextPaint,
        left: Float,
        baselineY: Float,
        maxWidth: Float,
        minSize: Float
    ) {
        val paint = TextPaint(basePaint)
        while (paint.textSize > minSize && paint.measureText(text) > maxWidth) {
            paint.textSize -= 2f
        }
        val ellipsized = TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()
        canvas.drawText(ellipsized, left, baselineY, paint)
    }
}
