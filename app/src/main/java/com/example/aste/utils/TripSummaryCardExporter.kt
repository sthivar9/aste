package com.example.aste.utils

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.example.aste.data.db.entity.RideSessionEntity
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object TripSummaryCardExporter {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350

    fun parseGeoJsonPoints(routeGeoJson: String): List<Pair<Double, Double>> {
        if (routeGeoJson.isBlank()) return emptyList()
        return try {
            val root = JSONObject(routeGeoJson)
            val coords = when {
                root.has("coordinates") -> root.getJSONArray("coordinates")
                root.has("geometry") -> root.getJSONObject("geometry").getJSONArray("coordinates")
                root.has("features") -> {
                    val features = root.getJSONArray("features")
                    if (features.length() > 0) {
                        features.getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
                    } else null
                }
                else -> null
            } ?: return emptyList()

            buildList {
                for (i in 0 until coords.length()) {
                    val pt = coords.getJSONArray(i)
                    if (pt.length() >= 2) {
                        val lon = pt.getDouble(0)
                        val lat = pt.getDouble(1)
                        add(lat to lon)
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun renderSummaryCardBitmap(
        session: RideSessionEntity,
        title: String,
        isLight: Boolean,
        prCount: Int,
        achievementCount: Int
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgColor = if (isLight) 0xFFF6F8FB.toInt() else 0xFF0F111A.toInt()
        val cardColor = if (isLight) 0xFFFFFFFF.toInt() else 0xFF171A26.toInt()
        val textPrimary = if (isLight) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        val textSecondary = if (isLight) 0xFF475569.toInt() else 0xFF94A3B8.toInt()
        val accentColor = when (session.transportMode) {
            "Walk" -> 0xFF10B981.toInt()
            "Bike" -> 0xFFF59E0B.toInt()
            "Car" -> 0xFF3B82F6.toInt()
            else -> 0xFF10B981.toInt()
        }

        canvas.drawColor(bgColor)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardColor }
        val cardRect = RectF(64f, 64f, WIDTH - 64f, HEIGHT - 64f)
        canvas.drawRoundRect(cardRect, 48f, 48f, cardPaint)

        // Header: Mode & Title
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(session.transportMode.uppercase(Locale.US), 120f, 160f, labelPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 54f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(title.take(28), 120f, 230f, titlePaint)

        // Route silhouette box
        val routeBox = RectF(120f, 280f, WIDTH - 120f, 740f)
        val routeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLight) 0xFFEEF2F7.toInt() else 0xFF1F2433.toInt()
        }
        canvas.drawRoundRect(routeBox, 32f, 32f, routeBgPaint)

        val points = parseGeoJsonPoints(session.routeGeoJson)
        if (points.size >= 2) {
            val minLat = points.minOf { it.first }
            val maxLat = points.maxOf { it.first }
            val minLon = points.minOf { it.second }
            val maxLon = points.maxOf { it.second }
            val latSpan = (maxLat - minLat).coerceAtLeast(1e-5)
            val lonSpan = (maxLon - minLon).coerceAtLeast(1e-5)
            val pad = 48f
            val drawW = routeBox.width() - pad * 2
            val drawH = routeBox.height() - pad * 2

            val path = Path()
            points.forEachIndexed { idx, (lat, lon) ->
                val x = routeBox.left + pad + ((lon - minLon) / lonSpan).toFloat() * drawW
                val y = routeBox.bottom - pad - ((lat - minLat) / latSpan).toFloat() * drawH
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                style = Paint.Style.STROKE
                strokeWidth = 10f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path, routePaint)
        }

        // Hero Distance
        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 96f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val distText = if (session.distanceMeters >= 1000.0) {
            String.format(Locale.US, "%.2f km", session.distanceMeters / 1000.0)
        } else {
            String.format(Locale.US, "%.0f m", session.distanceMeters)
        }
        canvas.drawText(distText, 120f, 880f, heroPaint)

        // Stats row
        val statValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 42f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val statLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 28f
        }
        val mins = session.durationSeconds / 60
        val secs = session.durationSeconds % 60
        val durText = String.format(Locale.US, "%dm %02ds", mins, secs)
        val avgText = String.format(Locale.US, "%.1f km/h", session.avgSpeedKmH)
        val climbText = String.format(Locale.US, "%.0f m", session.elevationGainMeters)

        canvas.drawText("DURATION", 120f, 970f, statLabelPaint)
        canvas.drawText(durText, 120f, 1020f, statValuePaint)

        canvas.drawText("AVG SPEED", 420f, 970f, statLabelPaint)
        canvas.drawText(avgText, 420f, 1020f, statValuePaint)

        canvas.drawText("CLIMB", 740f, 970f, statLabelPaint)
        canvas.drawText(climbText, 740f, 1020f, statValuePaint)

        // Badges summary
        if (prCount > 0 || achievementCount > 0) {
            val badgeText = buildList {
                if (prCount > 0) add("$prCount Personal Record${if (prCount > 1) "s" else ""}")
                if (achievementCount > 0) add("$achievementCount Achievement${if (achievementCount > 1) "s" else ""}")
            }.joinToString("  •  ")
            canvas.drawText(badgeText, 120f, 1120f, labelPaint)
        }

        // Branding footer
        canvas.drawText("Recorded with aste", 120f, HEIGHT - 120f, statLabelPaint)
        return bitmap
    }

    fun sharePngSummaryCard(
        context: Context,
        session: RideSessionEntity,
        title: String,
        isLight: Boolean,
        prCount: Int,
        achievementCount: Int
    ) {
        val bitmap = renderSummaryCardBitmap(session, title, isLight, prCount, achievementCount)
        val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        val file = File(dir, "aste_trip_${session.id}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Trip Summary"))
    }
}
