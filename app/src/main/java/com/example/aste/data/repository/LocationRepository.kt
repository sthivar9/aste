package com.example.aste.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.location.Location
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.aste.data.db.AppDatabase
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.data.model.TrackingUiState
import com.example.aste.utils.AltitudeFilter
import com.example.aste.utils.TripStatsCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val mainHandler = Handler(Looper.getMainLooper())

private const val TAG = "LocationRepository"
private const val PREFS_NAME = "location_cache_prefs"
private const val KEY_LAT = "cached_lat_bits"
private const val KEY_LNG = "cached_lng_bits"
private const val KEY_ALT = "cached_alt_bits"
private const val KEY_PENDING_SESSION = "pending_session_id"
private const val KEY_PENDING_PAUSED_MS = "pending_paused_duration_ms"
private const val KEY_PENDING_IS_PAUSED = "pending_is_paused"
private const val KEY_PENDING_PAUSE_START_MS = "pending_pause_start_ms"

// Flush accumulated track points to DB every N points to prevent OOM on long trips.
private const val TRACK_POINT_FLUSH_THRESHOLD = 100
// Retry cooldown when a previous flush failed and points remain queued above threshold.
private const val FLUSH_RETRY_INTERVAL_MS = 10_000L
// Cap in-memory live polyline points to keep Mapbox GeoJSON updates snappy on long trips.
private const val MAX_LIVE_ROUTE_POINTS = 500
// Throttle last-known-location SharedPreferences disk writes to reduce main-thread/flash churn.
private const val CACHE_WRITE_INTERVAL_MS = 20_000L
private const val CACHE_WRITE_DISTANCE_METERS = 25.0

object LocationRepository {

    private val _uiState = MutableStateFlow(TrackingUiState())
    val uiState: StateFlow<TrackingUiState> = _uiState.asStateFlow()

    private val _sessions = MutableStateFlow<List<RideSessionEntity>>(emptyList())
    val sessions: StateFlow<List<RideSessionEntity>> = _sessions.asStateFlow()

    @Volatile private var database: AppDatabase? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val recordingMutex = Mutex()
    private val flushMutex = Mutex()
    private val sessionLock = Any()

    private var timerJob: Job? = null

    // --- Active session accumulation state (guarded by sessionLock) ---
    private var isRecording = false
    private var isPaused = false
    private var pauseStartMillis = 0L
    private var pausedDurationMillis = 0L
    private var currentSessionId = 0L
    private var transportMode = "Walk"
    private var sessionStartTimeMillis = 0L
    private var lastRecordedLocation: Location? = null
    private var lastRecordedTimeMillis: Long? = null
    private var lastValidAltitudeMeters: Double? = null
    private val altitudeFilter = AltitudeFilter()
    private var lastAcceptedElapsedNanos: Long? = null
    private var lastAcceptedTimeMillis: Long? = null
    private var lastAcceptedLocation: Location? = null
    private var lastCacheWriteTimeMillis = 0L
    private var lastCacheLocation: Location? = null
    private var lastFlushRetryTimeMillis = 0L
    private var totalDistanceMeters = 0.0
    private var maxSpeedKmH = 0.0
    private var minElevationMeters = Double.MAX_VALUE
    private var maxElevationMeters = -Double.MAX_VALUE
    private var elevationGainMeters = 0.0
    private val pendingTrackPoints = mutableListOf<TrackPointEntity>()
    private val liveRouteBuffer = mutableListOf<Pair<Double, Double>>()

    private data class SessionSnapshot(
        val sessionId: Long,
        val transportMode: String,
        val startTimeMillis: Long,
        val activeDurationSeconds: Long,
        val totalDistanceMeters: Double,
        val maxSpeedKmH: Double,
        val minElevationMeters: Double,
        val maxElevationMeters: Double,
        val elevationGainMeters: Double
    )

    // ---------------------------------------------------------------------------------

    /**
     * Pure helper computing active (non-paused) elapsed seconds for a recording session.
     */
    fun computeActiveElapsedSeconds(
        nowMillis: Long,
        startTimeMillis: Long,
        pausedDurationMillis: Long,
        isPaused: Boolean,
        pauseStartMillis: Long
    ): Long {
        val currentPause = if (isPaused && pauseStartMillis > 0L) {
            (nowMillis - pauseStartMillis).coerceAtLeast(0L)
        } else {
            0L
        }
        val activeMillis = (nowMillis - startTimeMillis - pausedDurationMillis - currentPause)
            .coerceAtLeast(0L)
        return activeMillis / 1000L
    }

    private fun db(): AppDatabase? = database

    private fun getPrefs(context: Context? = null): SharedPreferences? {
        prefs?.let { return it }
        val ctx = context?.applicationContext ?: appContext ?: return null
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { prefs = it }
    }

    fun initCache(context: Context) {
        val applicationContext = context.applicationContext
        appContext = applicationContext
        database = AppDatabase.getInstance(applicationContext)
        val sharedPrefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sharedPrefs

        scope.launch {
            try {
                database!!.rideSessionDao().getAllSessions().collect { list ->
                    _sessions.value = list
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to observe sessions", e)
            }
        }

        try {
            if (sharedPrefs.contains(KEY_LAT) && sharedPrefs.contains(KEY_LNG)) {
                val lat = Double.fromBits(sharedPrefs.getLong(KEY_LAT, 0L))
                val lng = Double.fromBits(sharedPrefs.getLong(KEY_LNG, 0L))
                val alt = if (sharedPrefs.contains(KEY_ALT)) {
                    Double.fromBits(sharedPrefs.getLong(KEY_ALT, 0L))
                } else {
                    null
                }

                val cachedLocation = Location("cached_provider").apply {
                    latitude = lat
                    longitude = lng
                    if (alt != null && alt != 0.0) altitude = alt
                }
                _uiState.update {
                    it.copy(
                        currentLocation = cachedLocation,
                        altitudeMeters = if (alt != null && alt != 0.0) alt else null
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore cached location", e)
        }

        recoverPendingSession(sharedPrefs)
    }

    // ----------------------------- Crash recovery ------------------------------------

    private fun recoverPendingSession(sharedPrefs: SharedPreferences) {
        val pendingId = sharedPrefs.getLong(KEY_PENDING_SESSION, -1L)
        if (pendingId == -1L) return

        scope.launch {
            var shouldClearPending = false
            try {
                val dao = db()?.rideSessionDao() ?: return@launch
                val session = dao.getSessionById(pendingId)
                if (session == null) {
                    shouldClearPending = true
                    return@launch
                }

                val points = dao.getTrackPointsForSession(pendingId)
                if (points.size >= 2) {
                    val savedPausedMs = sharedPrefs.getLong(KEY_PENDING_PAUSED_MS, 0L)
                    val savedIsPaused = sharedPrefs.getBoolean(KEY_PENDING_IS_PAUSED, false)
                    val savedPauseStartMs = sharedPrefs.getLong(KEY_PENDING_PAUSE_START_MS, 0L)
                    val stats = TripStatsCalculator.computeStatsFromPoints(
                        points = points,
                        startTimeMillis = session.startTimeMillis,
                        pausedDurationMillis = savedPausedMs,
                        isPaused = savedIsPaused,
                        pauseStartMillis = savedPauseStartMs,
                        transportMode = session.transportMode
                    )
                    val recovered = session.copy(
                        endTimeMillis = stats.endTimeMillis,
                        durationSeconds = stats.durationSeconds,
                        distanceMeters = stats.distanceMeters,
                        avgSpeedKmH = stats.avgSpeedKmH,
                        maxSpeedKmH = stats.maxSpeedKmH,
                        minElevationMeters = stats.minElevationMeters,
                        maxElevationMeters = stats.maxElevationMeters,
                        elevationGainMeters = stats.elevationGainMeters
                    )
                    dao.updateSession(recovered)
                    shouldClearPending = true
                    Log.i(
                        TAG,
                        "Recovered incomplete session $pendingId with ${points.size} points (${stats.durationSeconds}s, paused=${savedPausedMs / 1000L}s)"
                    )
                } else {
                    dao.deleteSession(pendingId)
                    dao.deleteTrackPointsForSession(pendingId)
                    shouldClearPending = true
                    Log.w(TAG, "Discarded incomplete session $pendingId (insufficient points)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Crash recovery failed", e)
            } finally {
                if (shouldClearPending) {
                    clearPendingSessionPrefs(sharedPrefs)
                }
            }
        }
    }

    // ----------------------------- Session queries -----------------------------------

    suspend fun getSessionDetails(
        context: Context,
        sessionId: Long
    ): Pair<RideSessionEntity?, List<TrackPointEntity>> {
        return try {
            val dao = db()?.rideSessionDao() ?: AppDatabase.getInstance(context).rideSessionDao()
            Pair(dao.getSessionById(sessionId), dao.getTrackPointsForSession(sessionId))
        } catch (e: Exception) {
            Log.e(TAG, "getSessionDetails failed for $sessionId", e)
            Pair(null, emptyList())
        }
    }

    fun deleteTrip(context: Context, sessionId: Long) {
        scope.launch {
            try {
                val dao = db()?.rideSessionDao() ?: AppDatabase.getInstance(context).rideSessionDao()
                dao.deleteSessionWithPoints(sessionId)
            } catch (e: Exception) {
                Log.e(TAG, "deleteTrip failed for $sessionId", e)
            }
        }
    }

    // ----------------------------- Recording -----------------------------------------

    fun startRecording(mode: String = "Walk") {
        scope.launch {
            recordingMutex.withLock {
                val alreadyRecording = synchronized(sessionLock) { isRecording }
                if (alreadyRecording) return@withLock

                val dao = db()?.rideSessionDao() ?: run {
                    Log.e(TAG, "startRecording: DB not initialised")
                    return@withLock
                }

                val nowMillis = System.currentTimeMillis()
                val stub = RideSessionEntity(
                    transportMode = mode,
                    startTimeMillis = nowMillis,
                    endTimeMillis = nowMillis,
                    durationSeconds = 0L,
                    distanceMeters = 0.0,
                    avgSpeedKmH = 0.0,
                    maxSpeedKmH = 0.0,
                    minElevationMeters = 0.0,
                    maxElevationMeters = 0.0,
                    elevationGainMeters = 0.0,
                    routeGeoJson = ""
                )
                val sessionId = try {
                    dao.insertSession(stub)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to insert stub session", e)
                    return@withLock
                }

                persistPendingSessionState(
                    sessionId = sessionId,
                    pausedMs = 0L,
                    paused = false,
                    pauseStartMs = 0L
                )

                synchronized(sessionLock) {
                    isRecording = true
                    isPaused = false
                    pauseStartMillis = 0L
                    pausedDurationMillis = 0L
                    currentSessionId = sessionId
                    transportMode = mode
                    sessionStartTimeMillis = nowMillis
                    lastRecordedLocation = null
                    lastRecordedTimeMillis = null
                    lastValidAltitudeMeters = null
                    altitudeFilter.reset()
                    totalDistanceMeters = 0.0
                    maxSpeedKmH = 0.0
                    minElevationMeters = Double.MAX_VALUE
                    maxElevationMeters = -Double.MAX_VALUE
                    elevationGainMeters = 0.0
                    pendingTrackPoints.clear()
                    liveRouteBuffer.clear()
                }

                _uiState.update {
                    it.copy(
                        isRecordingSession = true,
                        isPaused = false,
                        activeSessionId = sessionId,
                        recordingTransportMode = mode,
                        recordingDistanceMeters = 0.0,
                        recordingDurationSeconds = 0L,
                        liveRoutePoints = emptyList()
                    )
                }

                startTimerTicker(nowMillis)
            }
        }
    }

    fun pauseRecording() {
        val now = System.currentTimeMillis()
        var sessionId = -1L
        var pausedMs = 0L
        val changed = synchronized(sessionLock) {
            if (!isRecording || isPaused) return@synchronized false
            isPaused = true
            pauseStartMillis = now
            sessionId = currentSessionId
            pausedMs = pausedDurationMillis
            true
        }
        if (changed) {
            // Stop the 1s timer coroutine while paused so it doesn't wake the CPU during breaks.
            timerJob?.cancel()
            timerJob = null
            persistPendingSessionState(
                sessionId = sessionId,
                pausedMs = pausedMs,
                paused = true,
                pauseStartMs = now
            )
            _uiState.update { it.copy(isPaused = true) }
        }
    }

    fun resumeRecording() {
        val now = System.currentTimeMillis()
        var sessionId = -1L
        var pausedMs = 0L
        var startMillis = 0L
        val changed = synchronized(sessionLock) {
            if (!isRecording || !isPaused) return@synchronized false
            if (pauseStartMillis > 0L) {
                pausedDurationMillis += (now - pauseStartMillis).coerceAtLeast(0L)
            }
            pauseStartMillis = 0L
            isPaused = false
            // Reset baselines so distance/elevation jumped during pause are NOT added.
            lastRecordedLocation = null
            lastRecordedTimeMillis = null
            lastValidAltitudeMeters = null
            altitudeFilter.reset()
            sessionId = currentSessionId
            pausedMs = pausedDurationMillis
            startMillis = sessionStartTimeMillis
            true
        }
        if (changed) {
            persistPendingSessionState(
                sessionId = sessionId,
                pausedMs = pausedMs,
                paused = false,
                pauseStartMs = 0L
            )
            _uiState.update { it.copy(isPaused = false) }
            startTimerTicker(startMillis)
        }
    }

    private fun persistPendingSessionState(
        sessionId: Long,
        pausedMs: Long,
        paused: Boolean,
        pauseStartMs: Long
    ) {
        getPrefs()?.edit()?.apply {
            if (sessionId > 0L) putLong(KEY_PENDING_SESSION, sessionId)
            putLong(KEY_PENDING_PAUSED_MS, pausedMs)
            putBoolean(KEY_PENDING_IS_PAUSED, paused)
            putLong(KEY_PENDING_PAUSE_START_MS, pauseStartMs)
            apply()
        }
    }

    private fun clearPendingSessionPrefs(sharedPrefs: SharedPreferences?) {
        sharedPrefs?.edit()?.apply {
            remove(KEY_PENDING_SESSION)
            remove(KEY_PENDING_PAUSED_MS)
            remove(KEY_PENDING_IS_PAUSED)
            remove(KEY_PENDING_PAUSE_START_MS)
            apply()
        }
    }

    private fun startTimerTicker(startTimeMillis: Long) {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val now = System.currentTimeMillis()
                var shouldRetryFlush = false
                val elapsed = synchronized(sessionLock) {
                    if (!isRecording || isPaused || sessionStartTimeMillis != startTimeMillis) {
                        return@synchronized null
                    }
                    if (pendingTrackPoints.size >= TRACK_POINT_FLUSH_THRESHOLD &&
                        now - lastFlushRetryTimeMillis >= FLUSH_RETRY_INTERVAL_MS
                    ) {
                        lastFlushRetryTimeMillis = now
                        shouldRetryFlush = true
                    }
                    computeActiveElapsedSeconds(
                        nowMillis = now,
                        startTimeMillis = sessionStartTimeMillis,
                        pausedDurationMillis = pausedDurationMillis,
                        isPaused = false,
                        pauseStartMillis = 0L
                    )
                } ?: break

                if (shouldRetryFlush) {
                    launch { flushTrackPoints() }
                }

                if (elapsed >= 0L) {
                    _uiState.update { it.copy(recordingDurationSeconds = elapsed) }
                }
            }
        }
    }

    fun updateLocation(location: Location, context: Context? = null) {
        context?.let {
            val ctx = it.applicationContext
            appContext = ctx
            if (prefs == null) {
                prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
        }

        val newElapsedNanos = location.elapsedRealtimeNanos.takeIf { it > 0L }
        val newTimeMillis = location.time.takeIf { it > 0L }
        val shouldSkip = synchronized(sessionLock) {
            val distFromLastAccepted = lastAcceptedLocation?.let { prev ->
                TripStatsCalculator.haversineDistanceMeters(
                    prev.latitude, prev.longitude,
                    location.latitude, location.longitude
                )
            }
            val accept = AltitudeFilter.shouldAcceptLocationFix(
                lastElapsedNanos = lastAcceptedElapsedNanos,
                lastTimeMillis = lastAcceptedTimeMillis,
                newElapsedNanos = newElapsedNanos,
                newTimeMillis = newTimeMillis,
                distanceDeltaMeters = distFromLastAccepted
            )
            if (accept) {
                lastAcceptedElapsedNanos = newElapsedNanos
                lastAcceptedTimeMillis = newTimeMillis
                lastAcceptedLocation = location
            }
            !accept
        }
        if (shouldSkip) return

        val rawAlt = if (location.hasAltitude() && location.altitude != 0.0 && location.altitude.isFinite()) {
            location.altitude
        } else {
            null
        }
        val verticalAccuracy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && location.hasVerticalAccuracy()) {
            location.verticalAccuracyMeters
        } else {
            null
        }
        val filteredAlt = synchronized(sessionLock) {
            altitudeFilter.process(rawAlt, verticalAccuracy)
        }
        val speedKmH = if (location.hasSpeed() && location.speed > 0f) location.speed * 3.6 else 0.0
        val accuracy = if (location.hasAccuracy()) location.accuracy else null

        _uiState.update {
            it.copy(
                currentLocation = location,
                altitudeMeters = filteredAlt ?: it.altitudeMeters,
                speedKmH = speedKmH.toInt(),
                gpsAccuracyMeters = accuracy,
                isGpsAvailable = true
            )
        }

        val nowCacheMillis = System.currentTimeMillis()
        val shouldWriteCache = synchronized(sessionLock) {
            val elapsedSinceWrite = nowCacheMillis - lastCacheWriteTimeMillis
            val movedEnough = lastCacheLocation?.let { prev ->
                TripStatsCalculator.haversineDistanceMeters(
                    prev.latitude, prev.longitude,
                    location.latitude, location.longitude
                ) >= CACHE_WRITE_DISTANCE_METERS
            } ?: true
            val write = lastCacheWriteTimeMillis == 0L ||
                elapsedSinceWrite >= CACHE_WRITE_INTERVAL_MS ||
                movedEnough
            if (write) {
                lastCacheWriteTimeMillis = nowCacheMillis
                lastCacheLocation = location
            }
            write
        }
        if (shouldWriteCache) {
            persistCachedLocation(context, location, filteredAlt)
        }

        val isAccurate = accuracy == null || accuracy <= TripStatsCalculator.MAX_ACCURACY_METERS
        if (!isAccurate) return

        val nowMillis = System.currentTimeMillis()
        var shouldFlush = false
        var updatedDistance: Double? = null
        var updatedElapsed: Long? = null
        var updatedLivePoints: List<Pair<Double, Double>>? = null

        synchronized(sessionLock) {
            if (!isRecording || isPaused) return

            val prev = lastRecordedLocation
            if (prev == null) {
                if (speedKmH > TripStatsCalculator.maxPlausibleSpeedKmH(transportMode)) {
                    Log.w(TAG, "Rejected implausible initial speed spike: %.1f km/h ($transportMode)".format(speedKmH))
                    return
                }
                lastRecordedLocation = location
                lastRecordedTimeMillis = nowMillis
                appendLivePoint(location.latitude, location.longitude)
            } else {
                val deltaDist = TripStatsCalculator.haversineDistanceMeters(
                    prev.latitude, prev.longitude,
                    location.latitude, location.longitude
                )
                val deltaTimeMs = nowMillis - (lastRecordedTimeMillis ?: nowMillis)
                if (!TripStatsCalculator.isPlausibleMovement(deltaDist, deltaTimeMs, speedKmH, transportMode)) {
                    Log.w(
                        TAG,
                        "Rejected GPS outlier jump ($transportMode): %.1fm in ${deltaTimeMs}ms (reported %.1f km/h)"
                            .format(deltaDist, speedKmH)
                    )
                    return
                }
                if (deltaDist >= TripStatsCalculator.MIN_DISTANCE_DELTA_METERS) {
                    totalDistanceMeters += deltaDist
                    lastRecordedLocation = location
                    lastRecordedTimeMillis = nowMillis
                    appendLivePoint(location.latitude, location.longitude)
                }
            }

            if (speedKmH > maxSpeedKmH) maxSpeedKmH = speedKmH

            if (filteredAlt != null) {
                if (filteredAlt < minElevationMeters) minElevationMeters = filteredAlt
                if (filteredAlt > maxElevationMeters) maxElevationMeters = filteredAlt

                val baseline = lastValidAltitudeMeters
                if (baseline == null || filteredAlt < baseline) {
                    lastValidAltitudeMeters = filteredAlt
                } else if (filteredAlt - baseline >= AltitudeFilter.MIN_FILTERED_ELEVATION_GAIN_METERS) {
                    elevationGainMeters += filteredAlt - baseline
                    lastValidAltitudeMeters = filteredAlt
                }
            }

            pendingTrackPoints.add(
                TrackPointEntity(
                    sessionId = currentSessionId,
                    timestampMillis = nowMillis,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    altitudeMeters = filteredAlt ?: 0.0,
                    speedKmH = speedKmH,
                    rawAltitudeMeters = rawAlt
                )
            )
            if (pendingTrackPoints.size >= TRACK_POINT_FLUSH_THRESHOLD) {
                shouldFlush = true
            }

            updatedDistance = totalDistanceMeters
            updatedElapsed = computeActiveElapsedSeconds(
                nowMillis = nowMillis,
                startTimeMillis = sessionStartTimeMillis,
                pausedDurationMillis = pausedDurationMillis,
                isPaused = false,
                pauseStartMillis = 0L
            )
            updatedLivePoints = liveRouteBuffer.toList()
        }

        if (shouldFlush) {
            scope.launch { flushTrackPoints() }
        }

        if (updatedDistance != null && updatedElapsed != null) {
            _uiState.update {
                it.copy(
                    recordingDistanceMeters = updatedDistance!!,
                    recordingDurationSeconds = updatedElapsed!!,
                    liveRoutePoints = updatedLivePoints ?: it.liveRoutePoints
                )
            }
        }
    }

    private fun persistCachedLocation(context: Context?, location: Location, altitudeMeters: Double?) {
        getPrefs(context)?.let { sharedPrefs ->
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

    private fun appendLivePoint(lat: Double, lng: Double) {
        liveRouteBuffer.add(lat to lng)
        if (liveRouteBuffer.size > MAX_LIVE_ROUTE_POINTS) {
            val last = liveRouteBuffer.last()
            val thinned = liveRouteBuffer.filterIndexed { index, _ -> index % 2 == 0 }.toMutableList()
            if (thinned.lastOrNull() != last) thinned.add(last)
            liveRouteBuffer.clear()
            liveRouteBuffer.addAll(thinned)
        }
    }

    private suspend fun flushTrackPoints() {
        flushMutex.withLock {
            val batch = synchronized(sessionLock) {
                if (pendingTrackPoints.isEmpty()) return@withLock
                pendingTrackPoints.toList().also { pendingTrackPoints.clear() }
            }
            val dao = db()?.rideSessionDao()
            if (dao == null) {
                Log.w(TAG, "flushTrackPoints: DB unavailable — restoring ${batch.size} points for retry")
                synchronized(sessionLock) { pendingTrackPoints.addAll(0, batch) }
                return@withLock
            }
            try {
                dao.insertTrackPoints(batch)
            } catch (e: Exception) {
                Log.e(TAG, "flushTrackPoints failed", e)
                synchronized(sessionLock) { pendingTrackPoints.addAll(0, batch) }
            }
        }
    }

    fun stopRecordingAndSave(context: Context? = null, onSaved: ((Long) -> Unit)? = null) {
        scope.launch {
            val endMillis = System.currentTimeMillis()
            recordingMutex.withLock {
                val snapshot = synchronized(sessionLock) {
                    if (!isRecording) return@withLock
                    val activeDuration = computeActiveElapsedSeconds(
                        nowMillis = endMillis,
                        startTimeMillis = sessionStartTimeMillis,
                        pausedDurationMillis = pausedDurationMillis,
                        isPaused = isPaused,
                        pauseStartMillis = pauseStartMillis
                    )
                    isRecording = false
                    isPaused = false
                    pauseStartMillis = 0L
                    pausedDurationMillis = 0L
                    liveRouteBuffer.clear()
                    SessionSnapshot(
                        sessionId = currentSessionId,
                        transportMode = transportMode,
                        startTimeMillis = sessionStartTimeMillis,
                        activeDurationSeconds = activeDuration,
                        totalDistanceMeters = totalDistanceMeters,
                        maxSpeedKmH = maxSpeedKmH,
                        minElevationMeters = minElevationMeters,
                        maxElevationMeters = maxElevationMeters,
                        elevationGainMeters = elevationGainMeters
                    )
                }

                timerJob?.cancel()
                timerJob = null

                val dao = db()?.rideSessionDao() ?: run {
                    Log.e(TAG, "stopRecordingAndSave: DB not initialised — trip data lost!")
                    return@withLock
                }

                val avgSpeed = TripStatsCalculator.computeAverageSpeedKmH(
                    distanceMeters = snapshot.totalDistanceMeters,
                    durationSeconds = snapshot.activeDurationSeconds
                )

                val finalMinElev = if (snapshot.minElevationMeters != Double.MAX_VALUE) snapshot.minElevationMeters else 0.0
                val finalMaxElev = if (snapshot.maxElevationMeters != -Double.MAX_VALUE) snapshot.maxElevationMeters else 0.0

                val finalLoc = synchronized(sessionLock) { lastAcceptedLocation }
                val finalAlt = synchronized(sessionLock) { altitudeFilter.currentFilteredAltitude() }
                if (finalLoc != null) {
                    persistCachedLocation(context, finalLoc, finalAlt)
                }

                flushTrackPoints()

                try {
                    val finalSession = RideSessionEntity(
                        id = snapshot.sessionId,
                        transportMode = snapshot.transportMode,
                        startTimeMillis = snapshot.startTimeMillis,
                        endTimeMillis = endMillis,
                        durationSeconds = snapshot.activeDurationSeconds,
                        distanceMeters = snapshot.totalDistanceMeters,
                        avgSpeedKmH = avgSpeed,
                        maxSpeedKmH = snapshot.maxSpeedKmH,
                        minElevationMeters = finalMinElev,
                        maxElevationMeters = finalMaxElev,
                        elevationGainMeters = snapshot.elevationGainMeters,
                        routeGeoJson = ""
                    )

                    dao.updateSession(finalSession)
                    clearPendingSessionPrefs(getPrefs(context))
                    _uiState.update { it.copy(activeSessionId = null) }

                    Log.i(
                        TAG,
                        "Session ${snapshot.sessionId} saved: %.2f km, ${snapshot.activeDurationSeconds}s"
                            .format(snapshot.totalDistanceMeters / 1000.0)
                    )

                    onSaved?.let { cb -> mainHandler.post { cb(snapshot.sessionId) } }
                } catch (e: Exception) {
                    Log.e(TAG, "stopRecordingAndSave DB write failed", e)
                }
            }

            _uiState.update {
                it.copy(
                    isRecordingSession = false,
                    isPaused = false,
                    activeSessionId = null,
                    recordingDistanceMeters = 0.0,
                    recordingDurationSeconds = 0L,
                    liveRoutePoints = emptyList()
                )
            }
        }
    }

    fun insertTestTrip(context: Context, onResult: ((Result<Unit>) -> Unit)? = null) {
        scope.launch {
            try {
                val dao = db()?.rideSessionDao() ?: AppDatabase.getInstance(context).rideSessionDao()
                val now = System.currentTimeMillis()

                val testSession = RideSessionEntity(
                    transportMode = "Bike",
                    startTimeMillis = now - 1_800_000L,
                    endTimeMillis = now,
                    durationSeconds = 1800L,
                    distanceMeters = 8450.0,
                    avgSpeedKmH = 16.9,
                    maxSpeedKmH = 28.4,
                    minElevationMeters = 120.0,
                    maxElevationMeters = 185.0,
                    elevationGainMeters = 65.0,
                    routeGeoJson = ""
                )
                val sessionId = dao.insertSession(testSession)

                val testPoints = listOf(
                    TrackPointEntity(sessionId = sessionId, timestampMillis = now - 1_800_000L, latitude = 37.7749, longitude = -122.4194, altitudeMeters = 120.0, speedKmH = 12.0),
                    TrackPointEntity(sessionId = sessionId, timestampMillis = now - 1_200_000L, latitude = 37.7849, longitude = -122.4094, altitudeMeters = 150.0, speedKmH = 22.5),
                    TrackPointEntity(sessionId = sessionId, timestampMillis = now - 600_000L,   latitude = 37.7949, longitude = -122.3994, altitudeMeters = 185.0, speedKmH = 28.4),
                    TrackPointEntity(sessionId = sessionId, timestampMillis = now,              latitude = 37.8049, longitude = -122.3894, altitudeMeters = 140.0, speedKmH = 15.0)
                )
                dao.insertTrackPoints(testPoints)

                onResult?.let { cb -> mainHandler.post { cb(Result.success(Unit)) } }
            } catch (e: Exception) {
                Log.e(TAG, "insertTestTrip failed", e)
                onResult?.let { cb -> mainHandler.post { cb(Result.failure(e)) } }
            }
        }
    }

    // ----------------------------- State helpers -------------------------------------

    fun updateGpsAvailability(isAvailable: Boolean) {
        _uiState.update { it.copy(isGpsAvailable = isAvailable) }
    }

    fun updateNetworkAvailability(isAvailable: Boolean) {
        _uiState.update { it.copy(isNetworkAvailable = isAvailable) }
    }

    fun updateTrackingStatus(isTracking: Boolean) {
        _uiState.update { it.copy(isTracking = isTracking) }
    }

    fun updatePowerMode(powerMode: GpsPowerMode) {
        _uiState.update { it.copy(powerMode = powerMode) }
    }

    fun setPulsingPuckEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isPulsingPuckEnabled = enabled) }
    }
}
