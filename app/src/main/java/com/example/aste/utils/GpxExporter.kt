package com.example.aste.utils

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object GpxExporter {

    private const val GPX_DIR = "gpx"
    private const val STALE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    private fun formatIsoUtc(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(millis.coerceAtLeast(0L)))
    }

    private fun escapeXml(input: String): String {
        return input
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    /**
     * Generates a valid GPX 1.1 XML string for the given trip session and track points.
     * Filters out NaN/infinite or out-of-range coordinates so output XML stays standards-compliant.
     */
    fun buildGpxXml(session: RideSessionEntity, points: List<TrackPointEntity>): String {
        val sortedValid = points
            .filter { GeoJsonRouteParser.isValidCoord(it.latitude, it.longitude) }
            .sortedBy { it.timestampMillis }
        val rawTitle = session.title?.takeIf { it.isNotBlank() }
            ?: "${session.transportMode} Trip #${session.id}"
        val trackName = escapeXml(rawTitle)
        val startTime = formatIsoUtc(session.startTimeMillis)

        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            appendLine(
                """<gpx version="1.1" creator="aste" xmlns="http://www.topografix.com/GPX/1/1">"""
            )
            appendLine("  <metadata>")
            appendLine("    <name>$trackName</name>")
            appendLine("    <time>$startTime</time>")
            appendLine("  </metadata>")
            appendLine("  <trk>")
            appendLine("    <name>$trackName</name>")
            appendLine("    <type>${escapeXml(session.transportMode)}</type>")
            appendLine("    <trkseg>")
            for (pt in sortedValid) {
                val lat = String.format(Locale.US, "%.7f", pt.latitude)
                val lon = String.format(Locale.US, "%.7f", pt.longitude)
                appendLine("""      <trkpt lat="$lat" lon="$lon">""")
                if (pt.altitudeMeters.isFinite() && pt.altitudeMeters != 0.0) {
                    val ele = String.format(Locale.US, "%.2f", pt.altitudeMeters)
                    appendLine("        <ele>$ele</ele>")
                }
                appendLine("        <time>${formatIsoUtc(pt.timestampMillis)}</time>")
                appendLine("      </trkpt>")
            }
            appendLine("    </trkseg>")
            appendLine("  </trk>")
            appendLine("</gpx>")
        }
    }

    /**
     * Writes the GPX XML off the main thread using a unique temp file and returns a share chooser Intent.
     */
    suspend fun createShareIntent(
        context: Context,
        session: RideSessionEntity,
        points: List<TrackPointEntity>
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            val gpxDir = File(appContext.cacheDir, GPX_DIR).apply { mkdirs() }
            TripSummaryCardExporter.cleanupStaleFiles(gpxDir, STALE_MAX_AGE_MS)

            val prefix = "aste_${session.transportMode.lowercase(Locale.US)}_trip_${session.id}_"
            val outFile = File.createTempFile(prefix, ".gpx", gpxDir)
            try {
                outFile.writeText(buildGpxXml(session, points), Charsets.UTF_8)
            } catch (e: Exception) {
                outFile.delete()
                throw e
            }

            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                outFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/gpx+xml"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, session.title?.ifBlank { null } ?: "${session.transportMode} Trip GPX")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(shareIntent, "Export GPX")
        }
    }

    /**
     * Writes the GPX XML to cache and opens the Android share sheet via FileProvider.
     */
    fun shareGpx(
        context: Context,
        session: RideSessionEntity,
        points: List<TrackPointEntity>
    ): Result<Unit> {
        return runCatching {
            val gpxDir = File(context.cacheDir, GPX_DIR).apply { mkdirs() }
            TripSummaryCardExporter.cleanupStaleFiles(gpxDir, STALE_MAX_AGE_MS)
            val prefix = "aste_${session.transportMode.lowercase(Locale.US)}_trip_${session.id}_"
            val outFile = File.createTempFile(prefix, ".gpx", gpxDir)
            try {
                outFile.writeText(buildGpxXml(session, points), Charsets.UTF_8)
            } catch (e: Exception) {
                outFile.delete()
                throw e
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/gpx+xml"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, session.title?.ifBlank { null } ?: "${session.transportMode} Trip GPX")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Export GPX"))
        }
    }
}
