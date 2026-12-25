package com.example.aste.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.location.Location
import android.util.Log
import com.example.aste.utils.TripStatsCalculator

/**
 * Snapshot of an in-progress recording session persisted for crash recovery.
 */
internal data class PendingSessionRecord(
    val sessionId: Long,
    val pausedDurationMillis: Long,
    val isPaused: Boolean,
    val pauseStartMillis: Long
)

/**
 * Cached last-known coordinates restored on cold app launch.
 */
internal data class CachedLocationRecord(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?
)

/**
 * Abstraction for persisting throttled last-known location and crash-recovery metadata.
 */
internal interface SessionCacheStore {
    fun initialize(context: Context)
    fun readCachedLocation(): CachedLocationRecord?
    fun maybeWriteCachedLocation(
        context: Context?,
        location: Location,
        altitudeMeters: Double?,
        nowMillis: Long,
        force: Boolean = false
    )
    fun readPendingSession(): PendingSessionRecord?
    fun savePendingSession(
        sessionId: Long,
        pausedDurationMillis: Long,
        isPaused: Boolean,
        pauseStartMillis: Long,
        context: Context? = null
    )
    fun clearPendingSession(context: Context? = null)
}

/**
 * [SharedPreferences]-backed implementation of [SessionCacheStore].
 * Throttles location writes to reduce main-thread and flash churn.
 */
internal class SharedPrefsSessionCacheStore(
    private val cacheWriteIntervalMs: Long = DEFAULT_CACHE_WRITE_INTERVAL_MS,
    private val cacheWriteDistanceMeters: Double = DEFAULT_CACHE_WRITE_DISTANCE_METERS
) : SessionCacheStore {

    @Volatile private var appContext: Context? = null
    @Volatile private var prefs: SharedPreferences? = null

    private val throttleLock = Any()
    private var lastCacheWriteTimeMillis = 0L
    private var lastCacheLocation: Location? = null

    override fun initialize(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun resolvePrefs(context: Context?): SharedPreferences? {
        prefs?.let { return it }
        val ctx = context?.applicationContext ?: appContext ?: return null
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { prefs = it }
    }

    override fun readCachedLocation(): CachedLocationRecord? {
        val sharedPrefs = resolvePrefs(null) ?: return null
        return try {
            if (!sharedPrefs.contains(KEY_LAT) || !sharedPrefs.contains(KEY_LNG)) return null
            val lat = Double.fromBits(sharedPrefs.getLong(KEY_LAT, 0L))
            val lng = Double.fromBits(sharedPrefs.getLong(KEY_LNG, 0L))
            val alt = if (sharedPrefs.contains(KEY_ALT)) {
                Double.fromBits(sharedPrefs.getLong(KEY_ALT, 0L)).takeIf { it != 0.0 }
            } else {
                null
            }
            CachedLocationRecord(latitude = lat, longitude = lng, altitudeMeters = alt)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore cached location", e)
            null
        }
    }

    override fun maybeWriteCachedLocation(
        context: Context?,
        location: Location,
        altitudeMeters: Double?,
        nowMillis: Long,
        force: Boolean
    ) {
        val shouldWrite = if (force) {
            synchronized(throttleLock) {
                lastCacheWriteTimeMillis = nowMillis
                lastCacheLocation = location
            }
            true
        } else {
            synchronized(throttleLock) {
                val elapsedSinceWrite = nowMillis - lastCacheWriteTimeMillis
                val movedEnough = lastCacheLocation?.let { prev ->
                    TripStatsCalculator.haversineDistanceMeters(
                        prev.latitude, prev.longitude,
                        location.latitude, location.longitude
                    ) >= cacheWriteDistanceMeters
                } ?: true
                val write = lastCacheWriteTimeMillis == 0L ||
                    elapsedSinceWrite >= cacheWriteIntervalMs ||
                    movedEnough
                if (write) {
                    lastCacheWriteTimeMillis = nowMillis
                    lastCacheLocation = location
                }
                write
            }
        }
        if (!shouldWrite) return

        resolvePrefs(context)?.let { sharedPrefs ->
            try {
                sharedPrefs.edit().apply {
                    putLong(KEY_LAT, location.latitude.toBits())
                    putLong(KEY_LNG, location.longitude.toBits())
                    if (altitudeMeters != null && altitudeMeters != 0.0) {
                        putLong(KEY_ALT, altitudeMeters.toBits())
                    }
                    apply()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to cache location", e)
            }
        }
    }

    override fun readPendingSession(): PendingSessionRecord? {
        val sharedPrefs = resolvePrefs(null) ?: return null
        val pendingId = sharedPrefs.getLong(KEY_PENDING_SESSION, -1L)
        if (pendingId == -1L) return null
        return PendingSessionRecord(
            sessionId = pendingId,
            pausedDurationMillis = sharedPrefs.getLong(KEY_PENDING_PAUSED_MS, 0L),
            isPaused = sharedPrefs.getBoolean(KEY_PENDING_IS_PAUSED, false),
            pauseStartMillis = sharedPrefs.getLong(KEY_PENDING_PAUSE_START_MS, 0L)
        )
    }

    override fun savePendingSession(
        sessionId: Long,
        pausedDurationMillis: Long,
        isPaused: Boolean,
        pauseStartMillis: Long,
        context: Context?
    ) {
        resolvePrefs(context)?.edit()?.apply {
            if (sessionId > 0L) putLong(KEY_PENDING_SESSION, sessionId)
            putLong(KEY_PENDING_PAUSED_MS, pausedDurationMillis)
            putBoolean(KEY_PENDING_IS_PAUSED, isPaused)
            putLong(KEY_PENDING_PAUSE_START_MS, pauseStartMillis)
            apply()
        }
    }

    override fun clearPendingSession(context: Context?) {
        resolvePrefs(context)?.edit()?.apply {
            remove(KEY_PENDING_SESSION)
            remove(KEY_PENDING_PAUSED_MS)
            remove(KEY_PENDING_IS_PAUSED)
            remove(KEY_PENDING_PAUSE_START_MS)
            apply()
        }
    }

    companion object {
        private const val TAG = "SessionCacheStore"
        private const val PREFS_NAME = "location_cache_prefs"
        private const val KEY_LAT = "cached_lat_bits"
        private const val KEY_LNG = "cached_lng_bits"
        private const val KEY_ALT = "cached_alt_bits"
        private const val KEY_PENDING_SESSION = "pending_session_id"
        private const val KEY_PENDING_PAUSED_MS = "pending_paused_duration_ms"
        private const val KEY_PENDING_IS_PAUSED = "pending_is_paused"
        private const val KEY_PENDING_PAUSE_START_MS = "pending_pause_start_ms"

        const val DEFAULT_CACHE_WRITE_INTERVAL_MS = 20_000L
        const val DEFAULT_CACHE_WRITE_DISTANCE_METERS = 25.0
    }
}
