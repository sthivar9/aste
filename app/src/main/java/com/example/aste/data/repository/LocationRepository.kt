package com.example.aste.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.aste.data.db.AppDatabase
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.data.model.TrackingUiState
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

// Flush accumulated track points to DB every N points to prevent OOM on long trips.
private const val TRACK_POINT_FLUSH_THRESHOLD = 100
// Cap in-memory live polyline points to keep Mapbox GeoJSON updates snappy on long trips.
private const val MAX_LIVE_ROUTE_POINTS = 500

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
    private var lastValidAltitudeMeters: Double? = null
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
                    val stats = TripStatsCalculator.computeStatsFromPoints(
                        points = points,
                        startTimeMillis = session.startTimeMillis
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
                        "Recovered incomplete session $pendingId with ${points.size} points (${stats.durationSeconds}s)"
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
                    sharedPrefs.edit().remove(KEY_PENDING_SESSION).apply()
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
                _sessions.value = dao.getAllSessionsList()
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

                getPrefs()?.edit()?.putLong(KEY_PENDING_SESSION, sessionId)?.apply()

                synchronized(sessionLock) {
                    isRecording = true
                    isPaused = false
                    pauseStartMillis = 0L
                    pausedDurationMillis = 0L
                    currentSessionId = sessionId
                    transportMode = mode
                    sessionStartTimeMillis = nowMillis
                    lastRecordedLocation = null
                    lastValidAltitudeMeters = null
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
        val changed = synchronized(sessionLock) {
            if (!isRecording || isPaused) return@synchronized false
            isPaused = true
            pauseStartMillis = now
            true
        }
        if (changed) {
            _uiState.update { it.copy(isPaused = true) }
        }
    }

    fun resumeRecording() {
        val now = System.currentTimeMillis()
        val changed = synchronized(sessionLock) {
            if (!isRecording || !isPaused) return@synchronized false
            if (pauseStartMillis > 0L) {
                pausedDurationMillis += (now - pauseStartMillis).coerceAtLeast(0L)
            }
            pauseStartMillis = 0L
            isPaused = false
            // Reset baselines so distance/elevation jumped during pause are NOT added.
            lastRecordedLocation = null
            lastValidAltitudeMeters = null
            true
        }
        if (changed) {
            _uiState.update { it.copy(isPaused = false) }
        }
    }

    private fun startTimerTicker(startTimeMillis: Long) {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                val elapsed = synchronized(sessionLock) {
                    if (!isRecording || sessionStartTimeMillis != startTimeMillis) return@synchronized null
                    if (isPaused) return@synchronized -1L
                    computeActiveElapsedSeconds(
                        nowMillis = System.currentTimeMillis(),
                        startTimeMillis = sessionStartTimeMillis,
                        pausedDurationMillis = pausedDurationMillis,
                        isPaused = isPaused,
                        pauseStartMillis = pauseStartMillis
                    )
                } ?: break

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

        val validAlt = if (location.hasAltitude() && location.altitude != 0.0) location.altitude else null
        val speedKmH = if (location.hasSpeed() && location.speed > 0f) location.speed * 3.6 else 0.0
        val accuracy = if (location.hasAccuracy()) location.accuracy else null

        _uiState.update {
            it.copy(
                currentLocation = location,
                altitudeMeters = validAlt ?: it.altitudeMeters,
                speedKmH = speedKmH.toInt(),
                gpsAccuracyMeters = accuracy,
                isGpsAvailable = true
            )
        }

        getPrefs(context)?.let { sharedPrefs ->
            try {
                sharedPrefs.edit().apply {
                    putLong(KEY_LAT, location.latitude.toBits())
                    putLong(KEY_LNG, location.longitude.toBits())
                    if (validAlt != null) putLong(KEY_ALT, validAlt.toBits())
                    apply()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to cache location", e)
            }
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
                lastRecordedLocation = location
                appendLivePoint(location.latitude, location.longitude)
            } else {
                val deltaDist = TripStatsCalculator.haversineDistanceMeters(
                    prev.latitude, prev.longitude,
                    location.latitude, location.longitude
                )
                if (deltaDist >= TripStatsCalculator.MIN_DISTANCE_DELTA_METERS) {
                    totalDistanceMeters += deltaDist
                    lastRecordedLocation = location
                    appendLivePoint(location.latitude, location.longitude)
                }
            }

            if (speedKmH > maxSpeedKmH) maxSpeedKmH = speedKmH

            if (validAlt != null) {
                if (validAlt < minElevationMeters) minElevationMeters = validAlt
                if (validAlt > maxElevationMeters) maxElevationMeters = validAlt

                val baseline = lastValidAltitudeMeters
                if (baseline == null || validAlt < baseline) {
                    lastValidAltitudeMeters = validAlt
                } else if (validAlt - baseline >= TripStatsCalculator.MIN_ELEVATION_GAIN_METERS) {
                    elevationGainMeters += validAlt - baseline
                    lastValidAltitudeMeters = validAlt
                }
            }

            pendingTrackPoints.add(
                TrackPointEntity(
                    sessionId = currentSessionId,
                    timestampMillis = nowMillis,
                    latitude = location.latitude,
                    longitude = location.longitude,
                    altitudeMeters = validAlt ?: 0.0,
                    speedKmH = speedKmH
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
            try {
                db()?.rideSessionDao()?.insertTrackPoints(batch)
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
                    getPrefs(context)?.edit()?.remove(KEY_PENDING_SESSION)?.apply()
                    _sessions.value = dao.getAllSessionsList()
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

                _sessions.value = dao.getAllSessionsList()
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
