package com.example.aste.utils

import com.example.aste.data.db.entity.TrackPointEntity
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

data class RouteCoord(val lat: Double, val lon: Double)

data class ProjectedCoord(val x: Float, val y: Float)

/**
 * Pure-Kotlin GeoJSON parser & aspect-ratio-preserving route projector.
 * Zero Android org.json dependency so it runs identically in pure-JVM unit tests and on device.
 */
object GeoJsonRouteParser {

    fun isValidCoord(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0

    /**
     * Resolves route segments from [routeGeoJson] if non-empty and valid; otherwise falls back
     * to persisted [trackPoints] (since active recordings store track points in Room).
     */
    fun resolveRouteSegments(
        routeGeoJson: String,
        trackPoints: List<TrackPointEntity> = emptyList()
    ): List<List<RouteCoord>> {
        val parsed = parseSegments(routeGeoJson)
        if (parsed.isNotEmpty()) return parsed
        return segmentsFromTrackPoints(trackPoints)
    }

    fun segmentsFromTrackPoints(points: List<TrackPointEntity>): List<List<RouteCoord>> {
        if (points.isEmpty()) return emptyList()
        val coords = points
            .sortedBy { it.timestampMillis }
            .filter { isValidCoord(it.latitude, it.longitude) }
            .map { RouteCoord(lat = it.latitude, lon = it.longitude) }
        return if (coords.isEmpty()) emptyList() else listOf(coords)
    }

    /**
     * Parses LineString, MultiLineString, Feature, FeatureCollection, and GeometryCollection
     * while preserving segment breaks and rejecting malformed / out-of-range coordinates.
     */
    fun parseSegments(routeGeoJson: String): List<List<RouteCoord>> {
        if (routeGeoJson.isBlank()) return emptyList()
        val root = try {
            SimpleJsonParser(routeGeoJson).parse()
        } catch (_: Exception) {
            return emptyList()
        }
        val segments = mutableListOf<List<RouteCoord>>()
        extractSegments(root, segments)
        return segments
    }

    private fun extractSegments(node: Any?, out: MutableList<List<RouteCoord>>) {
        val obj = node as? Map<*, *> ?: return
        val type = obj["type"] as? String
        when (type) {
            "FeatureCollection" -> {
                val features = obj["features"] as? List<*> ?: return
                features.forEach { extractSegments(it, out) }
            }
            "Feature" -> extractSegments(obj["geometry"], out)
            "GeometryCollection" -> {
                val geometries = obj["geometries"] as? List<*> ?: return
                geometries.forEach { extractSegments(it, out) }
            }
            "LineString" -> {
                val seg = parseCoordList(obj["coordinates"])
                if (seg.isNotEmpty()) out += seg
            }
            "MultiLineString" -> {
                val lines = obj["coordinates"] as? List<*> ?: return
                lines.forEach { line ->
                    val seg = parseCoordList(line)
                    if (seg.isNotEmpty()) out += seg
                }
            }
            else -> {
                // Best-effort fallback for minimal untyped GeoJSON payloads
                when {
                    obj["coordinates"] is List<*> -> {
                        val coords = obj["coordinates"] as List<*>
                        val first = coords.firstOrNull()
                        if (first is List<*> && first.firstOrNull() is List<*>) {
                            coords.forEach { line ->
                                val seg = parseCoordList(line)
                                if (seg.isNotEmpty()) out += seg
                            }
                        } else {
                            val seg = parseCoordList(coords)
                            if (seg.isNotEmpty()) out += seg
                        }
                    }
                    obj["geometry"] != null -> extractSegments(obj["geometry"], out)
                    obj["features"] is List<*> -> (obj["features"] as List<*>).forEach { extractSegments(it, out) }
                }
            }
        }
    }

    private fun parseCoordList(raw: Any?): List<RouteCoord> {
        val list = raw as? List<*> ?: return emptyList()
        val result = ArrayList<RouteCoord>(list.size)
        for (item in list) {
            val pair = item as? List<*> ?: continue
            if (pair.size < 2) continue
            val lon = (pair[0] as? Number)?.toDouble() ?: continue
            val lat = (pair[1] as? Number)?.toDouble() ?: continue
            if (isValidCoord(lat, lon)) {
                result += RouteCoord(lat = lat, lon = lon)
            }
        }
        return result
    }

    /**
     * Projects geographic segments into a box of [width] x [height] with balanced [padding],
     * preserving true geographic aspect ratio via a single uniform scale factor and
     * cos(midLat) longitude correction.
     */
    fun projectSegmentsToBox(
        segments: List<List<RouteCoord>>,
        width: Float,
        height: Float,
        padding: Float = 0f,
        offsetX: Float = 0f,
        offsetY: Float = 0f
    ): List<List<ProjectedCoord>> {
        val allPoints = segments.flatten()
        if (allPoints.isEmpty() || width <= 0f || height <= 0f) return emptyList()

        val innerW = (width - padding * 2f).coerceAtLeast(1f)
        val innerH = (height - padding * 2f).coerceAtLeast(1f)

        val minLat = allPoints.minOf { it.lat }
        val maxLat = allPoints.maxOf { it.lat }
        val minLon = allPoints.minOf { it.lon }
        val maxLon = allPoints.maxOf { it.lon }

        val midLatRad = Math.toRadians((minLat + maxLat) * 0.5)
        val lonScale = cos(midLatRad).coerceAtLeast(0.05)

        val geoW = (maxLon - minLon) * lonScale
        val geoH = maxLat - minLat

        // Single-point or zero-extent route centers gracefully inside the box.
        if (geoW <= 1e-9 && geoH <= 1e-9) {
            val cx = offsetX + width * 0.5f
            val cy = offsetY + height * 0.5f
            return segments.map { seg -> seg.map { ProjectedCoord(cx, cy) } }
        }

        val scale = when {
            geoW <= 1e-9 -> innerH / geoH
            geoH <= 1e-9 -> innerW / geoW
            else -> min(innerW / geoW, innerH / geoH)
        }

        val drawnW = geoW * scale
        val drawnH = geoH * scale
        val startX = offsetX + padding + ((innerW - drawnW) * 0.5).toFloat()
        val startY = offsetY + padding + ((innerH - drawnH) * 0.5).toFloat()

        return segments.map { seg ->
            seg.map { pt ->
                val x = startX + ((pt.lon - minLon) * lonScale * scale).toFloat()
                val y = startY + ((maxLat - pt.lat) * scale).toFloat()
                ProjectedCoord(x = x, y = y)
            }
        }
    }

    /**
     * Minimal strict JSON parser (RFC 8259 subset) so GeoJSON parsing works in pure JVM tests
     * and rejects malformed JSON cleanly.
     */
    private class SimpleJsonParser(private val input: String) {
        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (pos != input.length) throw IllegalArgumentException("Trailing characters at $pos")
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= input.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val ch = input[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected char '$ch' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (pos < input.length && input[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= input.length || input[pos] != '"') {
                    throw IllegalArgumentException("Expected string key at $pos")
                }
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when {
                    pos >= input.length -> throw IllegalArgumentException("Unterminated object")
                    input[pos] == ',' -> pos++
                    input[pos] == '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < input.length && input[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list += parseValue()
                skipWhitespace()
                when {
                    pos >= input.length -> throw IllegalArgumentException("Unterminated array")
                    input[pos] == ',' -> pos++
                    input[pos] == ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = input[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > input.length) throw IllegalArgumentException("Bad unicode escape")
                                val hex = input.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Double {
            val start = pos
            if (input[pos] == '-') pos++
            while (pos < input.length && input[pos].isDigit()) pos++
            if (pos < input.length && input[pos] == '.') {
                pos++
                if (pos >= input.length || !input[pos].isDigit()) {
                    throw IllegalArgumentException("Invalid decimal at $pos")
                }
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
                pos++
                if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
                if (pos >= input.length || !input[pos].isDigit()) {
                    throw IllegalArgumentException("Invalid exponent at $pos")
                }
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            val token = input.substring(start, pos)
            val value = token.toDoubleOrNull()
                ?: throw IllegalArgumentException("Invalid number '$token'")
            if (!value.isFinite()) throw IllegalArgumentException("Non-finite number '$token'")
            return value
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (!input.startsWith(expected, pos)) {
                throw IllegalArgumentException("Expected '$expected' at $pos")
            }
            pos += expected.length
            return result
        }

        private fun expect(ch: Char) {
            if (pos >= input.length || input[pos] != ch) {
                throw IllegalArgumentException("Expected '$ch' at $pos")
            }
            pos++
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }
    }
}
