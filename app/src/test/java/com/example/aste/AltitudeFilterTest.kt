package com.example.aste

import com.example.aste.utils.AltitudeFilter
import com.example.aste.utils.ElevationGainTracker
import com.example.aste.utils.calculateElevationGain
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
        assertFalse(AltitudeFilter.isReliableAltitude(120.0, 20.1f))
        assertTrue(AltitudeFilter.isReliableAltitude(120.0, 20.0f))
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

    @Test
    fun process_rejectsImpossibleVerticalSpeedJumpAndReanchorsAfterThreeConsistentFixes() {
        val filter = AltitudeFilter(windowSize = 5, emaAlpha = null)
        // Baseline at 100m at t=1s
        assertEquals(100.0, filter.process(100.0, 5f, timestampMillis = 1_000L, transportMode = "Walk")!!, 0.001)
        // Sudden +20m jump in 1s (20 m/s > 3.5 m/s Walk/Bike limit) -> rejected, holds 100m
        assertEquals(100.0, filter.process(120.0, 5f, timestampMillis = 2_000L, transportMode = "Walk")!!, 0.001)
        // Second consecutive outlier -> still holds 100m
        assertEquals(100.0, filter.process(121.0, 5f, timestampMillis = 3_000L, transportMode = "Walk")!!, 0.001)
        // Third consecutive shifted fix -> re-anchors cleanly
        assertEquals(122.0, filter.process(122.0, 5f, timestampMillis = 4_000L, transportMode = "Walk")!!, 0.001)
    }

    @Test
    fun process_allowsCarVerticalSpeedHigherThanWalkBike() {
        val walkFilter = AltitudeFilter(windowSize = 5, emaAlpha = null)
        walkFilter.process(100.0, 5f, timestampMillis = 1_000L, transportMode = "Bike")
        // 6 m/s exceeds Walk/Bike 3.5 m/s limit -> rejected
        assertEquals(100.0, walkFilter.process(106.0, 5f, timestampMillis = 2_000L, transportMode = "Bike")!!, 0.001)

        val carFilter = AltitudeFilter(windowSize = 5, emaAlpha = null)
        carFilter.process(100.0, 5f, timestampMillis = 1_000L, transportMode = "Car")
        // 6 m/s is within Car 8.0 m/s limit -> accepted (median of [100, 106] = 103)
        assertEquals(103.0, carFilter.process(106.0, 5f, timestampMillis = 2_000L, transportMode = "Car")!!, 0.001)
    }

    @Test
    fun process_defaultEmaAlphaSmoothsStepChange() {
        val filter = AltitudeFilter()
        assertEquals(100.0, filter.process(100.0, 5f, timestampMillis = 1_000L)!!, 0.001)
        // Step to 104m after 4s (1 m/s valid): median = 102, EMA(0.25) = 0.25*102 + 0.75*100 = 100.5
        val smoothed = filter.process(104.0, 5f, timestampMillis = 5_000L)!!
        assertEquals(100.5, smoothed, 0.001)
    }

    @Test
    fun process_fusesBarometerDeltaWhenSupplied() {
        val filter = AltitudeFilter(windowSize = 5, emaAlpha = 1.0)
        assertEquals(100.0, filter.process(100.0, 5f, timestampMillis = 1_000L)!!, 0.001)
        // GPS stays at 100m, barometer reports +2.0m climb:
        // fusedTarget = 0.70 * (100 + 2) + 0.30 * 100 = 101.4
        val fused = filter.process(
            rawAltitudeMeters = 100.0,
            verticalAccuracyMeters = 5f,
            timestampMillis = 3_000L,
            baroRelativeDeltaMeters = 2.0
        )!!
        assertEquals(101.4, fused, 0.001)
    }

    @Test
    fun calculateElevationGain_appliesHysteresisAndResetsAnchorDownward() {
        // Flat noise oscillating within ±2.5m accumulates zero climb
        val flatJitter = listOf(100.0, 102.0, 99.5, 102.5, 100.2, 101.8, 100.0)
        assertEquals(0.0, calculateElevationGain(flatJitter, thresholdMeters = 3.0), 0.001)

        // Climb +5m (gain=5, anchor=105), descend -4m (gain=5, anchor=101), climb +3.5m (gain=8.5, anchor=104.5)
        val rollingHills = listOf(100.0, 102.0, 105.0, 103.5, 101.0, 104.5)
        assertEquals(8.5, calculateElevationGain(rollingHills, thresholdMeters = 3.0), 0.001)

        // Stateful tracker keeps gain across clearAnchor (pause/resume)
        val tracker = ElevationGainTracker(thresholdMeters = 3.0)
        tracker.add(100.0)
        tracker.add(106.0) // +6m
        tracker.clearAnchor()
        tracker.add(150.0) // new anchor after pause, no fake +44m climb
        tracker.add(154.0) // +4m
        assertEquals(10.0, tracker.totalGainMeters, 0.001)
    }
}
