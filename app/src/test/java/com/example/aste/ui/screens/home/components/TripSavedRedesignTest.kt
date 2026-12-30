package com.example.aste.ui.screens.home.components

import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.utils.AchievementDefinition
import com.example.aste.utils.AchievementEvaluator
import com.example.aste.utils.TripSummaryTitleGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TripSavedRedesignTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun millisAt(hour: Int): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.DECEMBER, 30, hour, 30, 0)
        }.timeInMillis

    @Test
    fun `every achievement definition maps to a non-blank circular medal visual`() {
        assertEquals(31, AchievementDefinition.entries.size)
        AchievementDefinition.entries.forEach { def ->
            val visual = resolveAchievementBadgeVisual(def)
            assertTrue("Missing label for ${def.id}", visual.label.isNotBlank())
            assertTrue("Missing iconKey for ${def.id}", visual.iconKey.isNotBlank())
            assertTrue("Expected opaque color for ${def.id}", (visual.colorArgb ushr 24) == 0xFF)
        }
    }

    @Test
    fun `Pioneer and Speed Starter unlock for qualifying Bike trip and respect thresholds`() {
        assertEquals(2, AchievementEvaluator.RULESET_VERSION)
        val bikeTrip = RideSessionEntity(
            id = 10,
            transportMode = "Bike",
            startTimeMillis = millisAt(18),
            endTimeMillis = millisAt(18) + 209_000L,
            durationSeconds = 209L,
            distanceMeters = 481.0,
            avgSpeedKmH = 8.3,
            maxSpeedKmH = 19.0,
            minElevationMeters = 100.0,
            maxElevationMeters = 126.0,
            elevationGainMeters = 26.0,
            routeGeoJson = ""
        )
        val ids = AchievementEvaluator.evaluateNewAchievements(bikeTrip, listOf(bikeTrip), emptySet(), utc)
            .map { it.id }
            .toSet()
        assertTrue(AchievementDefinition.FIRST_BIKE.id in ids)
        assertTrue(AchievementDefinition.PIONEER.id in ids)
        assertTrue(AchievementDefinition.SPEED_STARTER.id in ids)

        // Short slow walk should unlock neither Pioneer nor Speed Starter
        val slowWalk = bikeTrip.copy(id = 11, transportMode = "Walk", distanceMeters = 120.0, maxSpeedKmH = 5.0)
        val walkIds = AchievementEvaluator.evaluateNewAchievements(slowWalk, listOf(slowWalk), emptySet(), utc)
            .map { it.id }
            .toSet()
        assertFalse(AchievementDefinition.PIONEER.id in walkIds)
        assertFalse(AchievementDefinition.SPEED_STARTER.id in walkIds)
    }

    @Test
    fun `dynamic greeting emoji reflects PR, milestone, time of day, and mode`() {
        assertEquals("🏆", TripSummaryTitleGenerator.generateGreetingEmoji("Bike", millisAt(18), hasPersonalRecord = true, timeZone = utc))
        assertEquals("🎉", TripSummaryTitleGenerator.generateGreetingEmoji("Bike", millisAt(18), isFirstInMode = true, timeZone = utc))
        assertEquals("🎉", TripSummaryTitleGenerator.generateGreetingEmoji("Walk", millisAt(10), newlyUnlockedCount = 1, timeZone = utc))
        assertEquals("🌅", TripSummaryTitleGenerator.generateGreetingEmoji("Walk", millisAt(7), timeZone = utc))
        assertEquals("🚴", TripSummaryTitleGenerator.generateGreetingEmoji("Bike", millisAt(14), timeZone = utc))
        assertEquals("🌇", TripSummaryTitleGenerator.generateGreetingEmoji("Car", millisAt(18), timeZone = utc))
        assertEquals("🌙", TripSummaryTitleGenerator.generateGreetingEmoji("Walk", millisAt(22), timeZone = utc))
    }

    @Test
    fun `hero distance formatting and gradient stops handle edge values`() {
        assertEquals("481 m", TripSavedRouteRenderer.formatHeroDistance(481.4))
        assertEquals("0 m", TripSavedRouteRenderer.formatHeroDistance(-10.0))
        assertEquals("1.25 km", TripSavedRouteRenderer.formatHeroDistance(1250.0))

        assertEquals(TripSavedRouteRenderer.HERO_COLOR_CYAN, TripSavedRouteRenderer.computeHeroSpeedColorArgb(0.0))
        assertEquals(TripSavedRouteRenderer.HERO_COLOR_GREEN, TripSavedRouteRenderer.computeHeroSpeedColorArgb(0.25))
        assertEquals(TripSavedRouteRenderer.HERO_COLOR_YELLOW, TripSavedRouteRenderer.computeHeroSpeedColorArgb(0.50))
        assertEquals(TripSavedRouteRenderer.HERO_COLOR_ORANGE, TripSavedRouteRenderer.computeHeroSpeedColorArgb(0.75))
        assertEquals(TripSavedRouteRenderer.HERO_COLOR_RED, TripSavedRouteRenderer.computeHeroSpeedColorArgb(1.0))

        assertEquals(0xFF22D3EE.toInt(), TripSavedRouteRenderer.computeHeroRouteGradientColorArgb(0.0))
        assertEquals(0xFFFF8A2B.toInt(), TripSavedRouteRenderer.computeHeroRouteGradientColorArgb(0.52))
        assertEquals(0xFFFF4757.toInt(), TripSavedRouteRenderer.computeHeroRouteGradientColorArgb(1.0))
    }
}
