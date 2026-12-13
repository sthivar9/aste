package com.example.aste.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.aste.MainActivity
import com.example.aste.data.repository.LocationRepository
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationAvailability
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class LocationTrackingService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient

    // Dedicated background thread for location callbacks — keeps work off the main thread.
    private val locationHandlerThread = HandlerThread("LocationCallbackThread")

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { location ->
                LocationRepository.updateLocation(location, this@LocationTrackingService)
            }
        }

        override fun onLocationAvailability(availability: LocationAvailability) {
            LocationRepository.updateGpsAvailability(availability.isLocationAvailable)
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        locationHandlerThread.start()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val intervalMs = intent?.getLongExtra(EXTRA_INTERVAL_MS, 3000L) ?: 3000L
        when (intent?.action) {
            ACTION_START -> startTracking(intervalMs)
            ACTION_STOP  -> stopTracking()
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startTracking(intervalMs: Long) {
        try {
            val notification = createNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }

            fusedLocationClient.removeLocationUpdates(locationCallback)

            val priority = if (intervalMs >= 30_000L)
                Priority.PRIORITY_BALANCED_POWER_ACCURACY
            else
                Priority.PRIORITY_HIGH_ACCURACY

            val locationRequest = LocationRequest.Builder(priority, intervalMs)
                .setMinUpdateIntervalMillis(intervalMs / 2)
                .build()

            // Use the background HandlerThread looper — not the main looper
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                locationHandlerThread.looper
            )

            LocationRepository.updateTrackingStatus(true)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopTracking() {
        try {
            fusedLocationClient.removeLocationUpdates(locationCallback)
            LocationRepository.updateTrackingStatus(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        locationHandlerThread.quitSafely()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Location Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active background location tracking notification"
            }
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Location Tracking Active")
            .setContentText("Monitoring location & GPS in background")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START      = "ACTION_START_TRACKING"
        const val ACTION_STOP       = "ACTION_STOP_TRACKING"
        const val EXTRA_INTERVAL_MS = "EXTRA_INTERVAL_MS"
        private const val CHANNEL_ID       = "location_tracking_channel"
        private const val NOTIFICATION_ID  = 1001
    }
}
