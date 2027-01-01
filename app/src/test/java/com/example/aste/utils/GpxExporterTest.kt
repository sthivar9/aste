package com.example.aste.utils

import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxExporterTest {

    private fun session(title: String? = "Morning & \"Hill\" <Walk>") = RideSessionEntity(
        id = 7,
        transportMode = "Walk",
        startTimeMillis = 1_700_000_000_000L,
        endTimeMillis = 1_700_000_600_000L,
        durationSeconds = 600L,
        distanceMeters = 1200.0,
        avgSpeedKmH = 7.2,
        maxSpeedKmH = 9.0,
        minElevationMeters = 10.0,
        maxElevationMeters = 30.0,
        elevationGainMeters = 20.0,
        routeGeoJson = "",
        title = title
    )

    @Test
    fun `escapes XML uses saved title and preserves lat lon order`() {
        val points = listOf(
            TrackPointEntity(sessionId = 7, timestampMillis = 1_700_000_010_000L, latitude = 12.9716, longitude = 77.5946, altitudeMeters = 920.0, speedKmH = 5.0),
            TrackPointEntity(sessionId = 7, timestampMillis = 1_700_000_020_000L, latitude = Double.NaN, longitude = 77.5950, altitudeMeters = 921.0, speedKmH = 5.0),
            TrackPointEntity(sessionId = 7, timestampMillis = 1_700_000_030_000L, latitude = 99.0, longitude = 77.5950, altitudeMeters = 922.0, speedKmH = 5.0)
        )
        val xml = GpxExporter.buildGpxXml(session(), points)
        assertTrue(xml.contains("<name>Morning &amp; &quot;Hill&quot; &lt;Walk&gt;</name>"))
        assertTrue(xml.contains("""lat="12.9716000" lon="77.5946000""""))
        assertFalse(xml.contains("NaN"))
        assertFalse(xml.contains("""lat="99.0000000""""))
    }

    @Test
    fun `produces valid empty trkseg when there are no points`() {
        val xml = GpxExporter.buildGpxXml(session(title = null), emptyList())
        assertTrue(xml.contains("<trkseg>"))
        assertTrue(xml.contains("</trkseg>"))
        assertFalse(xml.contains("<trkpt"))
    }

    @Test
    fun `builds clean lowercase GPX filename`() {
        val name = GpxExporter.buildExportFileName(session())
        assertTrue("Unexpected filename: $name", name.matches(Regex("^aste_walk_\\d{4}-\\d{2}-\\d{2}\\.gpx$")))
    }
}
