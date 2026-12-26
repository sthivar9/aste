package com.example.aste.utils

import com.example.aste.data.db.entity.TrackPointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoJsonRouteParserTest {

    @Test
    fun `parses LineString MultiLineString Feature FeatureCollection and GeometryCollection`() {
        val lineString = """{"type":"LineString","coordinates":[[77.5,12.9],[77.6,13.0]]}"""
        assertEquals(1, GeoJsonRouteParser.parseSegments(lineString).size)
        assertEquals(RouteCoord(12.9, 77.5), GeoJsonRouteParser.parseSegments(lineString)[0][0])

        val multiLine = """{"type":"MultiLineString","coordinates":[[[77.5,12.9],[77.51,12.91]],[[77.6,13.0],[77.61,13.01]]]}"""
        val multiSegs = GeoJsonRouteParser.parseSegments(multiLine)
        assertEquals(2, multiSegs.size)

        val feature = """{"type":"Feature","geometry":{"type":"LineString","coordinates":[[77.5,12.9],[77.6,13.0]]},"properties":{}}"""
        assertEquals(1, GeoJsonRouteParser.parseSegments(feature).size)

        val fc = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"LineString","coordinates":[[0,0],[1,1]]}},{"type":"Feature","geometry":{"type":"LineString","coordinates":[[2,2],[3,3]]}}]}"""
        assertEquals(2, GeoJsonRouteParser.parseSegments(fc).size)

        val gc = """{"type":"GeometryCollection","geometries":[{"type":"LineString","coordinates":[[10,20],[11,21]]}]}"""
        assertEquals(1, GeoJsonRouteParser.parseSegments(gc).size)
    }

    @Test
    fun `rejects malformed JSON and out-of-range coordinates`() {
        assertTrue(GeoJsonRouteParser.parseSegments("{not valid json").isEmpty())
        assertTrue(GeoJsonRouteParser.parseSegments("").isEmpty())

        val badCoords = """{"type":"LineString","coordinates":[[200.0,10.0],[77.5,95.0],[77.5,12.9],[77.6,13.0]]}"""
        val segs = GeoJsonRouteParser.parseSegments(badCoords)
        assertEquals(1, segs.size)
        assertEquals(2, segs[0].size)
    }

    @Test
    fun `falls back to track points when routeGeoJson is blank`() {
        val pts = listOf(
            TrackPointEntity(sessionId = 1, timestampMillis = 2000L, latitude = 12.91, longitude = 77.51, altitudeMeters = 900.0, speedKmH = 5.0),
            TrackPointEntity(sessionId = 1, timestampMillis = 1000L, latitude = 12.90, longitude = 77.50, altitudeMeters = 895.0, speedKmH = 4.0)
        )
        val segs = GeoJsonRouteParser.resolveRouteSegments("", pts)
        assertEquals(1, segs.size)
        assertEquals(RouteCoord(12.90, 77.50), segs[0][0])
        assertEquals(RouteCoord(12.91, 77.51), segs[0][1])
    }

    @Test
    fun `projectSegmentsToBox preserves geographic aspect ratio and handles single point`() {
        // Tall vertical segment near equator: lon span = 0.01, lat span = 0.02 -> drawn height should be ~2x drawn width
        val tall = listOf(listOf(RouteCoord(0.0, 0.0), RouteCoord(0.02, 0.01)))
        val projected = GeoJsonRouteParser.projectSegmentsToBox(tall, width = 400f, height = 400f, padding = 20f)
        val dx = projected[0][1].x - projected[0][0].x
        val dy = projected[0][0].y - projected[0][1].y
        assertEquals(2.0f, dy / dx, 0.05f)

        // Single point centers safely inside the box
        val single = listOf(listOf(RouteCoord(12.9, 77.5)))
        val singleProj = GeoJsonRouteParser.projectSegmentsToBox(single, width = 200f, height = 100f, padding = 10f)
        assertEquals(100f, singleProj[0][0].x, 0.1f)
        assertEquals(50f, singleProj[0][0].y, 0.1f)
    }
}
