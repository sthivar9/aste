package com.example.aste.data.repository

import com.example.aste.data.db.entity.TrackPointEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Buffers [TrackPointEntity] rows in memory and flushes them in batches to Room
 * to prevent OOM on long trips while restoring batches on transient DB failures.
 */
internal class TrackPointBatchBuffer(
    private val flushThreshold: Int = DEFAULT_FLUSH_THRESHOLD,
    private val retryIntervalMs: Long = DEFAULT_RETRY_INTERVAL_MS
) {
    private val lock = Any()
    private val flushMutex = Mutex()
    private val pendingPoints = mutableListOf<TrackPointEntity>()
    private var lastFlushRetryTimeMillis = 0L

    fun clear() {
        synchronized(lock) {
            pendingPoints.clear()
            lastFlushRetryTimeMillis = 0L
        }
    }

    /**
     * Adds [point] to the queue. Returns `true` when the queue reached [flushThreshold].
     */
    fun enqueue(point: TrackPointEntity): Boolean = synchronized(lock) {
        pendingPoints.add(point)
        pendingPoints.size >= flushThreshold
    }

    /**
     * Returns `true` if queued points remain above [flushThreshold] and the retry cooldown elapsed.
     */
    fun shouldRetryFlush(nowMillis: Long): Boolean = synchronized(lock) {
        if (pendingPoints.size >= flushThreshold && nowMillis - lastFlushRetryTimeMillis >= retryIntervalMs) {
            lastFlushRetryTimeMillis = nowMillis
            true
        } else {
            false
        }
    }

    fun pendingCount(): Int = synchronized(lock) { pendingPoints.size }

    /**
     * Drains queued points and persists them via [persist].
     * On failure or unavailable writer, restores the batch to the front of the queue.
     */
    suspend fun flush(
        persist: suspend (List<TrackPointEntity>) -> Boolean,
        onError: ((Throwable) -> Unit)? = null
    ) {
        flushMutex.withLock {
            val batch = synchronized(lock) {
                if (pendingPoints.isEmpty()) return@withLock
                pendingPoints.toList().also { pendingPoints.clear() }
            }
            val succeeded = try {
                persist(batch)
            } catch (e: Exception) {
                onError?.invoke(e)
                false
            }
            if (!succeeded) {
                synchronized(lock) {
                    pendingPoints.addAll(0, batch)
                }
            }
        }
    }

    companion object {
        const val DEFAULT_FLUSH_THRESHOLD = 100
        const val DEFAULT_RETRY_INTERVAL_MS = 10_000L
    }
}
