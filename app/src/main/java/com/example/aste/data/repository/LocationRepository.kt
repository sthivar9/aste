package com.example.aste.data.repository

import android.content.Context
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.aste.data.db.AppDatabase
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.data.model.TrackingUiState
import com.example.aste.data.remote.OpenMeteoElevationClient
import com.example.aste.utils.TripStatsCalculator
import com.example.aste.utils.calculateElevationGain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val mainHandler = Handler(Looper.getMainLooper())
private const val TAG = "LocationRepository"

/**
 * Facade coordinating location validation, active session accumulation, track-point batching,
 * crash recovery, post-trip DEM elevation correction, and reactive UI state streams.
 */
object LocationRepository {

    private val _uiState = MutableStateFlow(TrackingUiState())
    val uiState: StateFlow<TrackingUiState> = _uiState.asStateFlow()

    private val _sessions = MutableStateFlow<List<RideSessionEntity>>(emptyList())
    val sessions: StateFlow<List<RideSessionEntity>> = _sessions.asStateFlow()

    private val _elevationUpdatedSessionId = MutableSharedFlow<Long>(extraBufferCapacity = 8)
    /** Emits a session ID whenever post-trip Open-Meteo DEM elevation correction finishes updating Room. */
    val elevationUpdatedSessionId: SharedFlow<Long> = _elevationUpdatedSessionId.asSharedFlow()

    @Volatile private var database: AppDatabase? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val recordingMutex = Mutex()

    private val cacheStore: SessionCacheStore = SharedPrefsSessionCacheStore()
    private val fixProcessor = LocationFixProcessor()
    private val sessionAccumulator = ActiveSessionAccumulator()
    private val trackPointBuffer = TrackPointBatchBuffer()
    private val timerTicker = SessionTimerTicker()

    /**
     * Pure helper computing active (non-paused) elapsed seconds for a recording session.
     */
    fun computeActiveElapsedSeconds(
        nowMillis: Long,
        startTimeMillis: Long,
        pausedDurationMillis: Long,
        isPaused: Boolean,
        pauseStartMillis: Long
    ): Long = ActiveSessionAccumulator.computeActiveElapsedSeconds(
        nowMillis = nowMillis,
        startTimeMillis = startTimeMillis,
        pausedDurationMillis = pausedDurationMillis,
        isPaused = isPaused,
        pauseStartMillis = pauseStartMillis
    )

    private fun db(): AppDatabase? = database

    fun initCache(context: Context) {
        val applicationContext = context.applicationContext
        database = AppDatabase.getInstance(applicationContext)
        cacheStore.initialize(applicationContext)

        scope.launch {
            try {
                database?.rideSessionDao()?.getAllSessions()?.collect { list ->
                    _sessions.value = list
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to observe sessions", e)
            }
        }

        cacheStore.readCachedLocation()?.let { cached ->
            val cachedLocation = Location("cached_provider").apply {
                latitude = cached.latitude
                longitude = cached.longitude
                if (cached.altitudeMeters != null) altitude = cached.altitudeMeters
            }
            _uiState.update {
                it.copy(
                    currentLocation = cachedLocation,
                    altitudeMeters = cached.altitudeMeters
                )
            }
        }

        recoverPendingSession()
    }

    // ----------------------------- Crash recovery ------------------------------------

    private fun recoverPendingSession() {
        val pending = cacheStore.readPendingSession() ?: return

        scope.launch {
            var shouldClearPending = false
            try {
                val dao = db()?.rideSessionDao() ?: return@launch
                val session = dao.getSessionById(pending.sessionId)
                if (session == null) {
                    shouldClearPending = true
                    return@launch
                }

                val points = dao.getTrackPointsForSession(pending.sessionId)
                if (points.size >= 2) {
                    val stats = TripStatsCalculator.computeStatsFromPoints(
                        points = points,
                        startTimeMillis = session.startTimeMillis,
                        pausedDurationMillis = pending.pausedDurationMillis,
                        isPaused = pending.isPaused,
                        pauseStartMillis = pending.pauseStartMillis,
                        transportMode = session.transportMode
                    )
                    dao.updateSession(
                        session.copy(
                            endTimeMillis = stats.endTimeMillis,
                            durationSeconds = stats.durationSeconds,
                            distanceMeters = stats.distanceMeters,
                            avgSpeedKmH = stats.avgSpeedKmH,
                            maxSpeedKmH = stats.maxSpeedKmH,
                            minElevationMeters = stats.minElevationMeters,
                            maxElevationMeters = stats.maxElevationMeters,
                            elevationGainMeters = stats.elevationGainMeters
                        )
                    )
                    shouldClearPending = true
                    Log.i(
                        TAG,
                        "Recovered incomplete session ${pending.sessionId} with ${points.size} points (${stats.durationSeconds}s, paused=${pending.pausedDurationMillis / 1000L}s)"
                    )
                    scope.launch(Dispatchers.IO) {
                        enrichSessionWithDemElevation(pending.sessionId)
                    }
                } else {
                    dao.deleteSession(pending.sessionId)
                    dao.deleteTrackPointsForSession(pending.sessionId)
                    shouldClearPending = true
                    Log.w(TAG, "Discarded incomplete session ${pending.sessionId} (insufficient points)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Crash recovery failed", e)
            } finally {
                if (shouldClearPending) {
                    cacheStore.clearPendingSession()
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
                if (sessionAccumulator.isRecording()) return@withLock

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

                cacheStore.savePendingSession(
                    sessionId = sessionId,
                    pausedDurationMillis = 0L,
                    isPaused = false,
                    pauseStartMillis = 0L
                )

                fixProcessor.resetAltitudeFilter()
                trackPointBuffer.clear()
                sessionAccumulator.begin(sessionId = sessionId, mode = mode, startTimeMillis = nowMillis)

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
        val pending = sessionAccumulator.pause(System.currentTimeMillis()) ?: return
        // Stop the 1s timer coroutine while paused so it doesn't wake the CPU during breaks.
        timerTicker.stop()
        cacheStore.savePendingSession(
            sessionId = pending.sessionId,
            pausedDurationMillis = pending.pausedDurationMillis,
            isPaused = pending.isPaused,
            pauseStartMillis = pending.pauseStartMillis
        )
        _uiState.update { it.copy(isPaused = true) }
    }

    fun resumeRecording() {
        val (pending, startMillis) = sessionAccumulator.resume(System.currentTimeMillis()) ?: return
        fixProcessor.resetAltitudeFilter()
        cacheStore.savePendingSession(
            sessionId = pending.sessionId,
            pausedDurationMillis = pending.pausedDurationMillis,
            isPaused = pending.isPaused,
            pauseStartMillis = pending.pauseStartMillis
        )
        _uiState.update { it.copy(isPaused = false) }
        startTimerTicker(startMillis)
    }

    private fun startTimerTicker(startTimeMillis: Long) {
        timerTicker.start(scope, startTimeMillis) { expectedStart, now ->
            val elapsed = sessionAccumulator.activeElapsedSecondsIfRunning(expectedStart, now)
                ?: return@start false

            if (trackPointBuffer.shouldRetryFlush(now)) {
                launch { flushTrackPoints() }
            }

            if (elapsed >= 0L) {
                _uiState.update { it.copy(recordingDurationSeconds = elapsed) }
            }
            true
        }
    }

    fun updateLocation(
        location: Location,
        context: Context? = null,
        baroRelativeDeltaMeters: Double? = null
    ) {
        val currentState = _uiState.value
        val activeMode = if (currentState.isRecordingSession) currentState.recordingTransportMode else "Walk"
        val accepted = when (val result = fixProcessor.process(
            location = location,
            transportMode = activeMode,
            baroRelativeDeltaMeters = baroRelativeDeltaMeters
        )) {
            FixValidationResult.RejectedDuplicate -> return
            is FixValidationResult.Accepted -> result
        }

        _uiState.update {
            it.copy(
                currentLocation = accepted.location,
                altitudeMeters = accepted.filteredAltitudeMeters ?: it.altitudeMeters,
                speedKmH = accepted.speedKmH.toInt(),
                gpsAccuracyMeters = accepted.accuracyMeters,
                isGpsAvailable = true
            )
        }

        val nowMillis = System.currentTimeMillis()
        cacheStore.maybeWriteCachedLocation(
            context = context,
            location = accepted.location,
            altitudeMeters = accepted.filteredAltitudeMeters,
            nowMillis = nowMillis
        )

        if (!accepted.isAccurateForRecording) return

        val fixTimeMillis = accepted.location.time.takeIf { it > 0L } ?: nowMillis
        val recorded = sessionAccumulator.recordSample(
            latitude = accepted.location.latitude,
            longitude = accepted.location.longitude,
            speedKmH = accepted.speedKmH,
            rawAltitudeMeters = accepted.rawAltitudeMeters,
            filteredAltitudeMeters = accepted.filteredAltitudeMeters,
            nowMillis = nowMillis,
            fixTimeMillis = fixTimeMillis,
            onOutlierRejected = { message -> Log.w(TAG, message) }
        ) ?: return

        if (trackPointBuffer.enqueue(recorded.trackPoint)) {
            scope.launch { flushTrackPoints() }
        }

        _uiState.update {
            it.copy(
                recordingDistanceMeters = recorded.totalDistanceMeters,
                recordingDurationSeconds = recorded.activeDurationSeconds,
                liveRoutePoints = recorded.liveRoutePoints
            )
        }
    }

    private suspend fun flushTrackPoints() {
        trackPointBuffer.flush(
            persist = { batch ->
                val dao = db()?.rideSessionDao()
                if (dao == null) {
                    Log.w(TAG, "flushTrackPoints: DB unavailable — restoring ${batch.size} points for retry")
                    false
                } else {
                    dao.insertTrackPoints(batch)
                    true
                }
            },
            onError = { error -> Log.e(TAG, "flushTrackPoints failed", error) }
        )
    }

    fun stopRecordingAndSave(
        context: Context? = null,
        onSaved: ((Long) -> Unit)? = null,
        onFailed: (() -> Unit)? = null
    ) {
        scope.launch {
            val endMillis = System.currentTimeMillis()
            recordingMutex.withLock {
                val snapshot = sessionAccumulator.finish(endMillis) ?: run {
                    onFailed?.let { cb -> mainHandler.post { cb() } }
                    return@withLock
                }
                timerTicker.stop()

                val dao = db()?.rideSessionDao() ?: run {
                    Log.e(TAG, "stopRecordingAndSave: DB not initialised — trip data lost!")
                    onFailed?.let { cb -> mainHandler.post { cb() } }
                    return@withLock
                }

                val avgSpeed = TripStatsCalculator.computeAverageSpeedKmH(
                    distanceMeters = snapshot.totalDistanceMeters,
                    durationSeconds = snapshot.activeDurationSeconds
                )
                val finalMinElev = if (snapshot.minElevationMeters != Double.MAX_VALUE) snapshot.minElevationMeters else 0.0
                val finalMaxElev = if (snapshot.maxElevationMeters != -Double.MAX_VALUE) snapshot.maxElevationMeters else 0.0

                val (finalLoc, finalAlt) = fixProcessor.lastAcceptedLocationAndAltitude()
                if (finalLoc != null) {
                    cacheStore.maybeWriteCachedLocation(
                        context = context,
                        location = finalLoc,
                        altitudeMeters = finalAlt,
                        nowMillis = endMillis,
                        force = true
                    )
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
                    cacheStore.clearPendingSession(context)
                    _uiState.update { it.copy(activeSessionId = null) }

                    Log.i(
                        TAG,
                        "Session ${snapshot.sessionId} saved: %.2f km, ${snapshot.activeDurationSeconds}s"
                            .format(snapshot.totalDistanceMeters / 1000.0)
                    )

                    onSaved?.let { cb -> mainHandler.post { cb(snapshot.sessionId) } }

                    // Non-blocking background DEM correction using Open-Meteo Copernicus 90m elevation API.
                    scope.launch(Dispatchers.IO) {
                        enrichSessionWithDemElevation(snapshot.sessionId)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "stopRecordingAndSave DB write failed", e)
                    onFailed?.let { cb -> mainHandler.post { cb() } }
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

    /**
     * Fetches true terrain elevations from Open-Meteo for the saved session's track points,
     * recalculates min/max/climb with shared hysteresis (`3.0m`), updates Room atomically,
     * and notifies open Trip Complete / Analytics screens. Silently keeps filtered GPS
     * altitudes if offline or if the request fails/times out.
     */
    private suspend fun enrichSessionWithDemElevation(sessionId: Long) {
        val dao = db()?.rideSessionDao() ?: return
        runCatching {
            val points = dao.getTrackPointsForSession(sessionId)
            if (points.size < 2) {
                Log.d(TAG, "DEM elevation skipped for session $sessionId: insufficient points (${points.size})")
                return
            }
            val enrichedPoints = OpenMeteoElevationClient.enrichTrackPoints(points)
            if (enrichedPoints == null) {
                Log.w(TAG, "DEM elevation unavailable/failed for session $sessionId — keeping filtered GPS altitudes")
                return
            }

            val elevations = enrichedPoints.map { it.altitudeMeters }.filter { it.isFinite() }
            if (elevations.isEmpty()) {
                Log.w(TAG, "DEM elevation returned no finite values for session $sessionId")
                return
            }

            val minElev = elevations.minOrNull() ?: 0.0
            val maxElev = elevations.maxOrNull() ?: 0.0
            val elevGain = calculateElevationGain(elevations)

            dao.applyDemElevationUpdate(
                sessionId = sessionId,
                updatedPoints = enrichedPoints,
                minElev = minElev,
                maxElev = maxElev,
                elevGain = elevGain
            )
            _elevationUpdatedSessionId.tryEmit(sessionId)
            Log.i(
                TAG,
                "DEM elevation applied for session $sessionId: min=%.1fm max=%.1fm climb=%.1fm"
                    .format(minElev, maxElev, elevGain)
            )
        }.onFailure { error ->
            Log.w(TAG, "DEM elevation enrichment failed for session $sessionId: ${error.message}")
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
