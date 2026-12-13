package com.example.aste

import android.app.Application
import com.example.aste.data.repository.LocationRepository

class AsteApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialise DB and restore cached location once at process start.
        // This guarantees the database is never null when any component accesses the repository.
        LocationRepository.initCache(this)
    }
}
