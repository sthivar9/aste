package com.example.aste

import com.example.aste.utils.AltitudeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AltitudeFilterTest {

    @Test
    fun isReliableAltitude_rejectsZeroNaNAndPoorVerticalAccuracy() {
        assertFalse(AltitudeFilter.isReliableAltitude(null, null))
        assertFalse(AltitudeFilter.isReliableAltitude(0.0, 5f))
        assertFalse(AltitudeFilter.isReliableAltitude(Double.NaN, 5f))
        assertFalse(AltitudeFilter.isReliableAltitude(120.0, 0f))
        assertFalse(AltitudeFilter.isReliableAltitude(120.0, 15.1f))
        assertTrue(AltitudeFilter.isReliableAltitude(120.0, 15.0f))
        assertTrue(AltitudeFilter.isReliableAltitude(120.0, 4.5f))
        assertTrue(AltitudeFilter.isReliableAltitude(120.0, null))
    }

    @Test
    fun medianFilter_removesIsolatedAltitudeSpike() {
        val filter = AltitudeFilter(windowSize = 5, emaAlpha = null)
        val inputs = listOf(100.0, 100.5, 145.0, 100.2, 100.4, 100.3)
        val outputs = inputs.mapNotNull { filter.process(it, verticalAccuracyMeters = 4f) }

        // Even with a +45m spike in the middle, median stays ~100m.
        assertTrue("Expected spike to be rejected, got $outputs", outputs.all { it in 99.5..101.0 })
    }

    @Test
    fun process_rejectsNoisySampleAndRetainsLastFilteredValue() {
        val filter = AltitudeFilter(windowSize = 5, emaAlpha = null)
        assertNull(filter.process(100.0, verticalAccuracyMeters = 30f))
        assertEquals(120.0, filter.process(120.0, verticalAccuracyMeters = 5f)!!, 0.001)
        // Poor accuracy reading is ignored and last good filtered value is returned.
        assertEquals(120.0, filter.process(250.0, verticalAccuracyMeters = 40f)!!, 0.001)
    }

    @Test
    fun reset_clearsHistoryAcrossPauseResume() {
        val filter = AltitudeFilter(windowSize = 5, emaAlpha = null)
        filter.process(100.0, verticalAccuracyMeters = 4f)
        filter.process(101.0, verticalAccuracyMeters = 4f)
        filter.reset()
        assertNull(filter.currentFilteredAltitude())
        assertEquals(200.0, filter.process(200.0, verticalAccuracyMeters = 4f)!!, 0.001)
    }

    @Test
    fun filterSeries_tracksSteadyClimbSmoothly() {
        val raw = listOf(100.0, 102.0, 104.0, 106.0, 108.0, 110.0, 112.0, 114.0)
        val filtered = AltitudeFilter.filterSeries(raw, windowSize = 5, emaAlpha = 0.55)
        assertEquals(raw.size, filtered.size)
        assertTrue(
            "Filtered climb should be monotonically non-decreasing: $filtered",
            filtered.zipWithNext().all { (a, b) -> b >= a }
        )
        assertTrue(
            "Filtered climb should trend upward clearly: $filtered",
            filtered.last() > filtered.first() + 8.0
        )
    }

    @Test
    fun shouldAcceptLocationFix_rejectsDuplicateAndStaleFixes() {
        val t0 = 10_000_000_000L // 10s in nanos
        // Exact duplicate elapsedRealtimeNanos rejected
        assertFalse(
            AltitudeFilter.shouldAcceptLocationFix(
                lastElapsedNanos = t0,
                lastTimeMillis = 1000L,
                newElapsedNanos = t0,
                newTimeMillis = 1000L,
                distanceDeltaMeters = 0.0
            )
        )
        // Older monotonic timestamp rejected
        assertFalse(
            AltitudeFilter.shouldAcceptLocationFix(
                lastElapsedNanos = t0,
                lastTimeMillis = 1000L,
                newElapsedNanos = t0 - 1_000_000L,
                newTimeMillis = 1100L,
                distanceDeltaMeters = 10.0
            )
        )
        // Too-close duplicate (<500ms and <1m movement) rejected
        assertFalse(
            AltitudeFilter.shouldAcceptLocationFix(
                lastElapsedNanos = t0,
                lastTimeMillis = 1000L,
                newElapsedNanos = t0 + 200_000_000L,
                newTimeMillis = 1200L,
                distanceDeltaMeters = 0.3
            )
        )
        // Normal newer fix accepted
        assertTrue(
            AltitudeFilter.shouldAcceptLocationFix(
                lastElapsedNanos = t0,
                lastTimeMillis = 1000L,
                newElapsedNanos = t0 + 2_000_000_000L,
                newTimeMillis = 3000L,
                distanceDeltaMeters = 4.0
            )
        )
        // Fallback to wall-clock time when elapsedRealtimeNanos unavailable
        assertFalse(
            AltitudeFilter.shouldAcceptLocationFix(
                lastElapsedNanos = null,
                lastTimeMillis = 5000L,
                newElapsedNanos = null,
                newTimeMillis = 5000L,
                distanceDeltaMeters = 0.0
            )
        )
    }
}
