package com.example.aste.data.repository

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lifecycle-managed periodic ticker for updating active recording duration without waking
 * the CPU while paused or idle.
 */
internal class SessionTimerTicker(
    private val intervalMillis: Long = 1000L
) {
    private var timerJob: Job? = null

    fun start(
        scope: CoroutineScope,
        sessionStartTimeMillis: Long,
        onTick: suspend CoroutineScope.(sessionStartTimeMillis: Long, nowMillis: Long) -> Boolean
    ) {
        stop()
        timerJob = scope.launch {
            while (isActive) {
                delay(intervalMillis)
                val keepRunning = onTick(sessionStartTimeMillis, System.currentTimeMillis())
                if (!keepRunning) break
            }
        }
    }

    fun stop() {
        timerJob?.cancel()
        timerJob = null
    }
}
