package com.example.aste.data.repository

import android.content.Context
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.aste.data.db.AppDatabase
import com.example.aste.data.db.entity.RideSessionEntity
import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.model.GpsPowerMode
import com.example.aste.data.model.TrackingUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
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

object LocationRepository {

    private val _uiState = MutableStateFlow(TrackingUiState())
    val uiState: StateFlow<TrackingUiState> = _uiState.asStateFlow()

    private val _sessions = MutableStateFlow<List<RideSessionEntity>>(emptyList())
    val sessions: StateFlow<List<RideSessionEntity>> = _sessions.asStateFlow()

    private var database: AppDatabase? = null
    private var appContext: Context? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // Mutex guards startRecording / stopRecordingAndSave only.
    // updateLocation accumulation uses @Volatile fields + a separate lock just for the list.
    private val recordingMutex = Mutex()
    private val trackPointLock = Any()

    // --- Active session accumulation state ---
    @Volatile private var isRecording = false
    @Volatile private var currentSessionId = 0L
    @Volatile private var transportMode = "Walk"
    @Volatile private var sessionStartTimeMillis = 0L
    @Volatile private var lastRecordedLocation: Location? = null
    @Volatile private var totalDistanceMeters = 0.0
    @Volatile private var maxSpeedKmH = 0.0
    @Volatile private var minElevationMeters = Double.MAX_VALUE
    @Volatile private var maxElevationMeters = -Double.MAX_VALUE
    @Volatile private var elevationGainMeters = 0.0
    private val pendingTrackPoints = mutableListOf<TrackPointEntity>()

    // ---------------------------------------------------------------------------------

    private fun db(): AppDatabase? = database

    fun initCache(context: Context) {
        appContext = context.applicationContext
        database = AppDatabase.getInstance(context)

        // Subscribe to live Room changes so the sessions StateFlow always reflects DB state.
        scope.launch {
            try {
                database!!.rideSessionDao().getAllSessions().collect { list ->
                    _sessions.value = list
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to observe sessions", e)
            }
        }

        // Restore last known position from SharedPreferences (Double bits — full precision).
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.contains(KEY_LAT) && prefs.contains(KEY_LNG)) {
                val lat = Double.fromBits(prefs.getLong(KEY_LAT, 0L))
                val lng = Double.fromBits(prefs.getLong(KEY_LNG, 0L))
                val alt = if (prefs.contains(KEY_ALT))
                    Double.fromBits(prefs.getLong(KEY_ALT, 0L)) else null

                val cachedLocation = Location("cached_provider").apply {
                    latitude = lat
                    longitude = lng
                    if (alt != null) altitude = alt
                }
                _uiState.update { it.copy(
                    currentLocation = cachedLocation,
                    altitudeMeters = if (alt != null && alt != 0.0) alt else null
                )}
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore cached location", e)
        }

        // Crash recovery: if a session was started but never finished, mark it as incomplete.
        recoverPendingSession(context)
    }

    // ----------------------------- Crash recovery ------------------------------------

    private fun recoverPendingSession(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val pendingId = prefs.getLong(KEY_PENDING_SESSION, -1L)
        if (pendingId == -1L) return

        // A session was started but stopRecordingAndSave was never called (crash/kill).
        // Finalise it with whatever track points were already flushed to DB.
        scope.launch {
            try {
                val dao = db()?.rideSessionDao() ?: return@launch
                val session = dao.getSessionById(pendingId) ?: return@launch
                val points = dao.getTrackPointsForSession(pendingId)

                if (points.size >= 2) {
                    // Compute stats from the saved points
                    var dist = 0.0
                    var maxSpd = 0.0
                    var minAlt = Double.MAX_VALUE
                    var maxAlt = -Double.MAX_VALUE
                    var elevGain = 0.0
                    for (i in 1 until points.size) {
                        val prev = points[i - 1]
                        val curr = points[i]
                        val loc1 = Location("").apply { latitude = prev.latitude; longitude = prev.longitude }
                        val loc2 = Location("").apply { latitude = curr.latitude; longitude = curr.longitude }
                        dist += loc1.distanceTo(loc2).toDouble()
                        if (curr.speedKmH > maxSpd) maxSpd = curr.speedKmH
                        if (curr.altitudeMeters < minAlt) minAlt = curr.altitudeMeters
                        if (curr.altitudeMeters > maxAlt) maxAlt = curr.altitudeMeters
                        if (curr.altitudeMeters > prev.altitudeMeters)
                            elevGain += curr.altitudeMeters - prev.altitudeMeters
                    }
                    val durationSec = (session.endTimeMillis - session.startTimeMillis) / 1000L
                    val avgSpd = if (durationSec > 0) (dist / 1000.0) / (durationSec / 3600.0) else maxSpd

                    val recovered = session.copy(
                        endTimeMillis = points.last().timestampMillis,
                        durationSeconds = durationSec.coerceAtLeast(1L),
                        distanceMeters = dist,
                        avgSpeedKmH = avgSpd,
                        maxSpeedKmH = maxSpd,
                        minElevationMeters = if (minAlt != Double.MAX_VALUE) minAlt else 0.0,
                        maxElevationMeters = if (maxAlt != -Double.MAX_VALUE) maxAlt else 0.0,
                        elevationGainMeters = elevGain
                    )
                    // Update the row in-place with computed stats
                    dao.updateSession(recovered)
                    Log.i(TAG, "Recovered incomplete session $pendingId with ${points.size} points")
                } else {
                    // Not enough points — discard the orphan session
                    dao.deleteSession(pendingId)
                    dao.deleteTrackPointsForSession(pendingId)
                    Log.w(TAG, "Discarded incomplete session $pendingId (insufficient points)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Crash recovery failed", e)
            } finally {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().remove(KEY_PENDING_SESSION).apply()
            }
        }
    }

    // ----------------------------- Session queries -----------------------------------

    fun getAllSessions(context: Context): Flow<List<RideSessionEntity>> {
        return try {
            AppDatabase.getInstance(context).rideSessionDao().getAllSessions()
        } catch (e: Exception) {
            Log.e(TAG, "getAllSessions failed", e)
            emptyFlow()
        }
    }

    suspend fun getSessionDetails(
        context: Context,
        sessionId: Long
    ): Pair<RideSessionEntity?, List<TrackPointEntity>> {
        return try {
            val dao = AppDatabase.getInstance(context).rideSessionDao()
            Pair(dao.getSessionById(sessionId), dao.getTrackPointsForSession(sessionId))
        } catch (e: Exception) {
            Log.e(TAG, "getSessionDetails failed for $sessionId", e)
            Pair(null, emptyList())
        }
    }

    fun deleteTrip(context: Context, sessionId: Long) {
        scope.launch {
            try {
                val dao = AppDatabase.getInstance(context).rideSessionDao()
                dao.deleteTrackPointsForSession(sessionId)
                dao.deleteSession(sessionId)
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
                if (isRecording) return@withLock

                val dao = db()?.rideSessionDao() ?: run {
                    Log.e(TAG, "startRecording: DB not initialised")
                    return@withLock
                }

                val nowMillis = System.currentTimeMillis()

                // Write an in-progress session row immediately so we have a real sessionId
                // for all track-point flushes during recording, and for crash recovery.
                val stub = RideSessionEntity(
                    transportMode = mode,
                    startTimeMillis = nowMillis,
                    endTimeMillis = nowMillis,       // updated on stop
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

                // Mark as pending so crash recovery can find it
                appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    ?.edit()?.putLong(KEY_PENDING_SESSION, sessionId)?.apply()

                // Reset all accumulation state
                isRecording = true
                currentSessionId = sessionId
                transportMode = mode
                sessionStartTimeMillis = nowMillis
                lastRecordedLocation = _uiState.value.currentLocation
                totalDistanceMeters = 0.0
                maxSpeedKmH = 0.0
                minElevationMeters = Double.MAX_VALUE
                maxElevationMeters = -Double.MAX_VALUE
                elevationGainMeters = 0.0
                synchronized(trackPointLock) { pendingTrackPoints.clear() }
                _uiState.value.currentLocation?.let { loc ->
                    val alt = if (loc.hasAltitude() && loc.altitude != 0.0) loc.altitude else 0.0
                    val spd = if (loc.hasSpeed() && loc.speed > 0f) loc.speed * 3.6 else 0.0
                    synchronized(trackPointLock) {
                        pendingTrackPoints.add(TrackPointEntity(
                            sessionId = sessionId,
                            timestampMillis = nowMillis,
                            latitude = loc.latitude,
                            longitude = loc.longitude,
                            altitudeMeters = alt,
                            speedKmH = spd
                        ))
                    }
                }

                _uiState.update { it.copy(
                    isRecordingSession = true,
                    recordingDistanceMeters = 0.0,
                    recordingDurationSeconds = 0L
                )}
            }
        }
    }

    fun updateLocation(location: Location, context: Context? = null) {
        context?.let { appContext = it.applicationContext }

        val validAlt = if (location.hasAltitude() && location.altitude != 0.0) location.altitude else null
        val speedKmH = if (location.hasSpeed() && location.speed > 0f) location.speed * 3.6 else 0.0

        // Update live UI state immediately — StateFlow.update is thread-safe
        _uiState.update { it.copy(
            currentLocation = location,
            altitudeMeters = validAlt ?: it.altitudeMeters,
            speedKmH = speedKmH.toInt(),
            isGpsAvailable = true
        )}

        // Cache to SharedPreferences using full Double precision
        val ctx = context?.applicationContext ?: appContext
        ctx?.let {
            try {
                it.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
                    putLong(KEY_LAT, location.latitude.toBits())
                    putLong(KEY_LNG, location.longitude.toBits())
                    if (validAlt != null) putLong(KEY_ALT, validAlt.toBits())
                    apply()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to cache location", e)
            }
        }

        // Accumulate session data — volatile reads/writes for scalars, synchronized for the list
        if (!isRecording) return

        val nowMillis = System.currentTimeMillis()
        val elapsedSec = (nowMillis - sessionStartTimeMillis) / 1000L

        lastRecordedLocation?.let { prev ->
            totalDistanceMeters += prev.distanceTo(location).toDouble()
            if (validAlt != null && prev.hasAltitude() && validAlt > prev.altitude) {
                elevationGainMeters += validAlt - prev.altitude
            }
        }
        if (speedKmH > maxSpeedKmH) maxSpeedKmH = speedKmH
        if (validAlt != null) {
            if (validAlt < minElevationMeters) minElevationMeters = validAlt
            if (validAlt > maxElevationMeters) maxElevationMeters = validAlt
        }
        lastRecordedLocation = location

        val newPoint = TrackPointEntity(
            sessionId = currentSessionId,
            timestampMillis = nowMillis,
            latitude = location.latitude,
            longitude = location.longitude,
            altitudeMeters = validAlt ?: 0.0,
            speedKmH = speedKmH
        )

        var shouldFlush = false
        synchronized(trackPointLock) {
            pendingTrackPoints.add(newPoint)
            if (pendingTrackPoints.size >= TRACK_POINT_FLUSH_THRESHOLD) shouldFlush = true
        }

        if (shouldFlush) {
            scope.launch { flushTrackPoints() }
        }

        _uiState.update { it.copy(
            recordingDistanceMeters = totalDistanceMeters,
            recordingDurationSeconds = elapsedSec
        )}
    }

    // Safe to call from any thread — uses trackPointLock for the list
    private suspend fun flushTrackPoints() {
        val batch = synchronized(trackPointLock) {
            if (pendingTrackPoints.isEmpty()) return
            val b = pendingTrackPoints.toList()
            pendingTrackPoints.clear()
            b
        }
        try {
            db()?.rideSessionDao()?.insertTrackPoints(batch)
        } catch (e: Exception) {
            Log.e(TAG, "flushTrackPoints failed", e)
            synchronized(trackPointLock) { pendingTrackPoints.addAll(0, batch) }
        }
    }

    fun stopRecordingAndSave(context: Context? = null, onSaved: (() -> Unit)? = null) {
        scope.launch {
            recordingMutex.withLock {
                if (!isRecording) return@withLock
                isRecording = false

                val dao = db()?.rideSessionDao() ?: run {
                    Log.e(TAG, "stopRecordingAndSave: DB not initialised — trip data lost!")
                    return@withLock
                }

                val endMillis = System.currentTimeMillis()
                val durationSec = (endMillis - sessionStartTimeMillis) / 1000L
                val distKm = totalDistanceMeters / 1000.0
                val durationHrs = durationSec / 3600.0
                val avgSpeed = if (durationHrs > 0) distKm / durationHrs else maxSpeedKmH

                val finalMinElev = if (minElevationMeters != Double.MAX_VALUE) minElevationMeters else 0.0
                val finalMaxElev = if (maxElevationMeters != -Double.MAX_VALUE) maxElevationMeters else 0.0

                // Flush any remaining unsaved track points
                flushTrackPoints()

                try {
                    // Update the stub row in-place with final stats — no delete+reinsert needed
                    val finalSession = RideSessionEntity(
                        id = currentSessionId,
                        transportMode = transportMode,
                        startTimeMillis = sessionStartTimeMillis,
                        endTimeMillis = endMillis,
                        durationSeconds = durationSec,
                        distanceMeters = totalDistanceMeters,
                        avgSpeedKmH = avgSpeed,
                        maxSpeedKmH = maxSpeedKmH,
                        minElevationMeters = finalMinElev,
                        maxElevationMeters = finalMaxElev,
                        elevationGainMeters = elevationGainMeters,
                        routeGeoJson = ""
                    )

                    dao.updateSession(finalSession)

                    // Clear the crash-recovery marker — session is complete
                    val ctx = context?.applicationContext ?: appContext
                    ctx?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        ?.edit()?.remove(KEY_PENDING_SESSION)?.apply()

                    // Force-refresh the sessions StateFlow immediately
                    val fresh = dao.getAllSessionsList()
                    _sessions.value = fresh

                    Log.i(TAG, "Session ${currentSessionId} saved: %.2f km, ${durationSec}s".format(distKm))

                    // Invoke callback on the main thread — Toast requires it
                    onSaved?.let { cb -> mainHandler.post { cb() } }

                } catch (e: Exception) {
                    Log.e(TAG, "stopRecordingAndSave DB write failed", e)
                }
            }

            _uiState.update { it.copy(
                isRecordingSession = false,
                recordingDistanceMeters = 0.0,
                recordingDurationSeconds = 0L
            )}
        }
    }

    fun insertTestTrip(context: Context) {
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

                val fresh = dao.getAllSessionsList()
                _sessions.value = fresh
                mainHandler.post {
                    Toast.makeText(context.applicationContext, "Test trip created!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e(TAG, "insertTestTrip failed", e)
                mainHandler.post {
                    Toast.makeText(context.applicationContext, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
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
