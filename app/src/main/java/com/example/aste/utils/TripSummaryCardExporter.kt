package com.example.aste.utils

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.example.aste.data.db.entity.AchievementEntity
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.ui.screens.home.components.TripSavedRouteRenderer
import com.example.aste.ui.screens.home.components.resolveAchievementBadgeVisual
import com.mapbox.maps.EdgeInsets
import com.mapbox.maps.Style
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object TripSummaryCardExporter {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350
    private const val SIDE_PAD = 56f
    private const val SHARED_CARDS_DIR = "shared_cards"
    private const val STALE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    fun renderSummaryCardBitmap(
        session: RideSessionEntity,
        title: String,
        isLight: Boolean,
        prCount: Int,
        achievementCount: Int,
        trackPoints: List<TrackPointEntity> = emptyList(),
        currentStreakDays: Int = 0,
        longestStreakDays: Int = currentStreakDays,
        isFirstInMode: Boolean = false,
        unlockedAchievements: List<AchievementEntity> = emptyList(),
        mapSnapshotBitmap: Bitmap? = null
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgColor = if (isLight) 0xFFF6F8FB.toInt() else 0xFF0F111A.toInt()
        val surfaceColor = if (isLight) 0xFFFFFFFF.toInt() else 0xFF171A26.toInt()
        val routeBgColor = if (isLight) 0xFFEEF2F7.toInt() else 0xFF1F2433.toInt()
        val borderColor = if (isLight) 0xFFE2E8F0.toInt() else 0xFF2A3042.toInt()
        val hairlineColor = if (isLight) Color.argb(24, 15, 23, 42) else Color.argb(22, 255, 255, 255)
        val textPrimary = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val textSecondary = if (isLight) 0xFF475569.toInt() else 0xFF94A3B8.toInt()
        val accentColor = when (session.transportMode) {
            "Walk" -> 0xFF10B981.toInt()
            "Bike" -> 0xFFF59E0B.toInt()
            "Car" -> 0xFF3B82F6.toInt()
            else -> 0xFF10B981.toInt()
        }
        val accentSoft = Color.argb(if (isLight) 30 else 42, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        val goldColor = if (isLight) 0xFFD97706.toInt() else 0xFFFBBF24.toInt()

        canvas.drawColor(bgColor)

        val contentWidth = (WIDTH - SIDE_PAD * 2).toInt()

        // 1. Top bar: outlined mode pill + brand tag
        val modeText = session.transportMode.uppercase(Locale.US)
        val modePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 26f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pillW = modePaint.measureText(modeText) + 56f
        val pillRect = RectF(SIDE_PAD, 48f, SIDE_PAD + pillW, 98f)
        canvas.drawRoundRect(pillRect, 25f, 25f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSoft })
        canvas.drawRoundRect(
            pillRect,
            25f,
            25f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
        )
        val pillBaseline = pillRect.centerY() - (modePaint.descent() + modePaint.ascent()) / 2f
        canvas.drawText(modeText, pillRect.left + 28f, pillBaseline, modePaint)

        val brandTopPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("aste", WIDTH - SIDE_PAD, 82f, brandTopPaint)

        // 2. Dynamic headline + celebration emoji
        val headlineText = TripSummaryTitleGenerator.generateGreetingHeadline(session.transportMode, session.startTimeMillis)
        val emoji = TripSummaryTitleGenerator.generateGreetingEmoji(
            transportMode = session.transportMode,
            startTimeMillis = session.startTimeMillis,
            hasPersonalRecord = prCount > 0,
            isFirstInMode = isFirstInMode,
            newlyUnlockedCount = achievementCount
        )
        val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headlineHeight = drawStaticText(
            canvas = canvas,
            text = "$headlineText $emoji",
            paint = headlinePaint,
            left = SIDE_PAD,
            top = 122f,
            maxWidth = contentWidth,
            maxLines = 2
        )

        // 3. Full-bleed Map Hero Banner (Snapshotter bitmap or gradient silhouette fallback)
        val mapTop = (122f + headlineHeight + 24f).coerceAtMost(240f)
        val mapHeight = 500f
        val mapBottom = mapTop + mapHeight
        val mapRect = RectF(0f, mapTop, WIDTH.toFloat(), mapBottom)

        canvas.drawRect(mapRect, Paint().apply { color = routeBgColor })
        if (mapSnapshotBitmap != null && !mapSnapshotBitmap.isRecycled) {
            canvas.drawBitmap(mapSnapshotBitmap, null, mapRect, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            val segments = GeoJsonRouteParser.resolveRouteSegments(session.routeGeoJson, trackPoints)
            val speeds = TripSavedRouteRenderer.buildNormalizedSpeeds(session.routeGeoJson, trackPoints)
            if (segments.isNotEmpty()) {
                val projected = GeoJsonRouteParser.projectSegmentsToBox(
                    segments = segments,
                    width = WIDTH.toFloat(),
                    height = mapHeight - 130f,
                    padding = 64f,
                    offsetY = mapTop + 20f
                )
                val screenSegs = projected.map { seg -> seg.map { PointF(it.x, it.y) } }
                TripSavedRouteRenderer.drawRouteAndPinsOnCanvas(
                    canvas = canvas,
                    screenSegments = screenSegs,
                    normalizedSpeeds = speeds,
                    transportMode = session.transportMode,
                    scale = 1.9f,
                    isLight = isLight
                )
            } else {
                val emptyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textSecondary
                    textSize = 30f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("Route preview unavailable", WIDTH / 2f, mapTop + mapHeight / 2f - 20f, emptyPaint)
            }
        }

        // Top & bottom scrim blends into bgColor
        val topScrim = Paint().apply {
            shader = LinearGradient(
                0f, mapTop, 0f, mapTop + 72f,
                intArrayOf(bgColor, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, mapTop, WIDTH.toFloat(), mapTop + 72f, topScrim)

        val bottomScrim = Paint().apply {
            shader = LinearGradient(
                0f, mapBottom - 220f, 0f, mapBottom,
                intArrayOf(Color.TRANSPARENT, Color.argb(180, Color.red(bgColor), Color.green(bgColor), Color.blue(bgColor)), bgColor),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, mapBottom - 220f, WIDTH.toFloat(), mapBottom, bottomScrim)

        // 4. Overlaid gradient hero distance + title + Completed pill
        val distText = TripSavedRouteRenderer.formatHeroDistance(session.distanceMeters)
        val heroPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 92f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        while (heroPaint.textSize > 52f && heroPaint.measureText(distText) > contentWidth * 0.72f) {
            heroPaint.textSize -= 2f
        }
        val distW = heroPaint.measureText(distText).coerceAtLeast(120f)
        heroPaint.shader = LinearGradient(
            SIDE_PAD, 0f, SIDE_PAD + distW, 0f,
            intArrayOf(
                if (isLight) 0xFF0284C7.toInt() else 0xFF38BDF8.toInt(),
                textPrimary,
                accentColor
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        val heroBaseline = mapBottom - 78f
        canvas.drawText(distText, SIDE_PAD, heroBaseline, heroPaint)

        val safeTitle = title.ifBlank { "${session.transportMode} Trip" }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val maxSubW = contentWidth - 200f
        val ellipsizedTitle = TextUtils.ellipsize(safeTitle, subtitlePaint, maxSubW, TextUtils.TruncateAt.END).toString()
        val subBaseline = mapBottom - 26f
        canvas.drawText(ellipsizedTitle, SIDE_PAD, subBaseline, subtitlePaint)

        val subW = subtitlePaint.measureText(ellipsizedTitle)
        val completedPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val compText = "Completed"
        val compW = completedPaint.measureText(compText) + 34f
        val compRect = RectF(SIDE_PAD + subW + 18f, subBaseline - 28f, SIDE_PAD + subW + 18f + compW, subBaseline + 8f)
        canvas.drawRoundRect(compRect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentSoft })
        canvas.drawRoundRect(
            compRect,
            18f,
            18f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
            }
        )
        val compBase = compRect.centerY() - (completedPaint.descent() + completedPaint.ascent()) / 2f
        canvas.drawText(compText, compRect.left + 17f, compBase, completedPaint)

        // 5. Borderless 3×2 icon stats grid with hairline dividers
        val gridTop = mapBottom + 24f
        val rowH = 104f
        val halfW = contentWidth / 2f
        val hairlinePaint = Paint().apply { color = hairlineColor; strokeWidth = 2f }

        val durHours = session.durationSeconds / 3600
        val durMins = (session.durationSeconds % 3600) / 60
        val durSecs = session.durationSeconds % 60
        val durText = if (durHours > 0) {
            String.format(Locale.US, "%dh %02dm", durHours, durMins)
        } else {
            String.format(Locale.US, "%dm %02ds", durMins, durSecs)
        }
        val avgLabel = if (session.transportMode == "Walk") "Avg Pace" else "Avg Speed"
        val avgText = when {
            session.transportMode == "Walk" && session.avgSpeedKmH > 0.0 -> {
                val totalSec = Math.round(3600.0 / session.avgSpeedKmH).coerceAtLeast(0L)
                String.format(Locale.US, "%d:%02d min/km", totalSec / 60L, totalSec % 60L)
            }
            session.transportMode == "Walk" -> "--:-- min/km"
            else -> String.format(Locale.US, "%.1f km/h", session.avgSpeedKmH.coerceAtLeast(0.0))
        }
        val maxText = String.format(Locale.US, "%.1f km/h", session.maxSpeedKmH.coerceAtLeast(0.0))
        val climbText = String.format(Locale.US, "%.0f m", session.elevationGainMeters.coerceAtLeast(0.0))
        val curStreakText = "$currentStreakDays day${if (currentStreakDays == 1) "" else "s"}"
        val longStreakText = "$longestStreakDays day${if (longestStreakDays == 1) "" else "s"}"

        val rows = listOf(
            Triple(0xFF38BDF8.toInt(), "Duration", durText) to Triple(0xFF34D399.toInt(), avgLabel, avgText),
            Triple(0xFFFB923C.toInt(), "Max Speed", maxText) to Triple(0xFFA78BFA.toInt(), "Climb", climbText),
            Triple(0xFFF97316.toInt(), "Current Streak", curStreakText) to Triple(0xFFFBBF24.toInt(), "Longest Streak", longStreakText)
        )

        rows.forEachIndexed { idx, (left, right) ->
            val yTop = gridTop + idx * rowH
            val midY = yTop + rowH / 2f
            drawGridCell(canvas, SIDE_PAD, midY, halfW - 18f, left.first, left.second, left.third, textPrimary, textSecondary)
            canvas.drawLine(SIDE_PAD + halfW, yTop + 18f, SIDE_PAD + halfW, yTop + rowH - 18f, hairlinePaint)
            drawGridCell(canvas, SIDE_PAD + halfW + 32f, midY, halfW - 32f, right.first, right.second, right.third, textPrimary, textSecondary)
            if (idx < rows.lastIndex) {
                canvas.drawLine(SIDE_PAD, yTop + rowH, WIDTH - SIDE_PAD, yTop + rowH, hairlinePaint)
            }
        }

        // 6. Optional milestone strip + circular achievement medals
        var cursorY = gridTop + rows.size * rowH + 22f
        if (isFirstInMode || prCount > 0) {
            val stripRect = RectF(SIDE_PAD, cursorY, WIDTH - SIDE_PAD, cursorY + 76f)
            val stripTint = if (prCount > 0) goldColor else accentColor
            canvas.drawRoundRect(stripRect, 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = surfaceColor })
            canvas.drawRoundRect(
                stripRect,
                20f,
                20f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = borderColor
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                }
            )
            val stripText = when {
                prCount > 0 -> "$prCount New Personal Record${if (prCount > 1) "s" else ""}"
                else -> "First ${session.transportMode} Logged"
            }
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = stripTint }
            canvas.drawCircle(stripRect.left + 36f, stripRect.centerY(), 11f, dotPaint)
            val stripTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (prCount > 0) goldColor else textPrimary
                textSize = 28f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val sBase = stripRect.centerY() - (stripTextPaint.descent() + stripTextPaint.ascent()) / 2f
            canvas.drawText(stripText, stripRect.left + 64f, sBase, stripTextPaint)
            cursorY += 102f
        }

        val badgesToDraw = unlockedAchievements.take(4)
        if (badgesToDraw.isNotEmpty() && cursorY + 110f < HEIGHT - 60f) {
            val step = 148f
            badgesToDraw.forEachIndexed { idx, ach ->
                val def = AchievementDefinition.fromId(ach.id)
                val visual = def?.let { resolveAchievementBadgeVisual(it) }
                val badgeColor = visual?.colorArgb ?: 0xFFA855F7.toInt()
                val label = visual?.label ?: ach.id
                val cx = SIDE_PAD + 44f + idx * step
                val cy = cursorY + 34f
                canvas.drawCircle(
                    cx, cy, 30f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(42, Color.red(badgeColor), Color.green(badgeColor), Color.blue(badgeColor))
                    }
                )
                canvas.drawCircle(
                    cx, cy, 30f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = badgeColor
                        style = Paint.Style.STROKE
                        strokeWidth = 3f
                    }
                )
                canvas.drawCircle(cx, cy, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = badgeColor })

                val badgeLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = badgeColor
                    textSize = 20f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
                val shortLabel = TextUtils.ellipsize(label, badgeLabelPaint, step - 12f, TextUtils.TruncateAt.END).toString()
                canvas.drawText(shortLabel, cx, cy + 56f, badgeLabelPaint)
            }
        } else if (achievementCount > 0 && cursorY + 40f < HEIGHT - 60f) {
            val badgeSummaryPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                textSize = 26f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText(
                "$achievementCount Achievement${if (achievementCount > 1) "s" else ""} Unlocked",
                SIDE_PAD,
                cursorY + 34f,
                badgeSummaryPaint
            )
        }

        // 7. Footer branding
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 24f
        }
        canvas.drawText("Recorded with aste", SIDE_PAD, HEIGHT - 36f, footerPaint)
        return bitmap
    }

    private fun drawGridCell(
        canvas: Canvas,
        left: Float,
        centerY: Float,
        maxWidth: Float,
        dotColor: Int,
        label: String,
        value: String,
        textPrimary: Int,
        textSecondary: Int
    ) {
        val accentBg = Color.argb(44, Color.red(dotColor), Color.green(dotColor), Color.blue(dotColor))
        val iconCx = left + 22f
        canvas.drawCircle(iconCx, centerY, 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentBg })
        canvas.drawCircle(iconCx, centerY, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor })

        val textLeft = left + 62f
        val textMaxW = (maxWidth - 62f).coerceAtLeast(60f)
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 22f
        }
        val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        drawFittedSingleLine(canvas, label, labelPaint, textLeft, centerY - 8f, textMaxW, minSize = 18f)
        drawFittedSingleLine(canvas, value, valuePaint, textLeft, centerY + 30f, textMaxW, minSize = 22f)
    }

    /**
     * Captures the Mapbox Snapshotter hero map (if online and route has >= 2 points), then renders
     * and writes the 1080×1350 PNG card off the main thread using a unique temp file.
     */
    suspend fun createShareIntent(
        context: Context,
        session: RideSessionEntity,
        title: String,
        isLight: Boolean,
        prCount: Int,
        achievementCount: Int,
        trackPoints: List<TrackPointEntity>,
        currentStreakDays: Int,
        longestStreakDays: Int = currentStreakDays,
        isFirstInMode: Boolean = false,
        unlockedAchievements: List<AchievementEntity> = emptyList(),
        mapStyleUri: String = if (isLight) Style.LIGHT else Style.DARK
    ): Result<Intent> {
        val snapshot = TripSavedRouteRenderer.captureRouteSnapshot(
            context = context,
            routeGeoJson = session.routeGeoJson,
            trackPoints = trackPoints,
            transportMode = session.transportMode,
            styleUri = mapStyleUri,
            widthPx = WIDTH,
            heightPx = 500,
            pixelRatio = 1f,
            edgeInsets = EdgeInsets(70.0, 90.0, 155.0, 90.0),
            pinScale = 2.0f,
            isLight = isLight
        )

        return withContext(Dispatchers.IO) {
            runCatching {
                val appContext = context.applicationContext
                val dir = File(appContext.cacheDir, SHARED_CARDS_DIR).apply { mkdirs() }
                cleanupStaleFiles(dir)

                val bitmap = try {
                    renderSummaryCardBitmap(
                        session = session,
                        title = title,
                        isLight = isLight,
                        prCount = prCount,
                        achievementCount = achievementCount,
                        trackPoints = trackPoints,
                        currentStreakDays = currentStreakDays,
                        longestStreakDays = longestStreakDays,
                        isFirstInMode = isFirstInMode,
                        unlockedAchievements = unlockedAchievements,
                        mapSnapshotBitmap = snapshot
                    )
                } finally {
                    snapshot?.recycle()
                }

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
