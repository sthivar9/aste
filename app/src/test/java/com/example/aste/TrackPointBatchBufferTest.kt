package com.example.aste

import com.example.aste.data.db.entity.TrackPointEntity
import com.example.aste.data.repository.TrackPointBatchBuffer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackPointBatchBufferTest {

    private fun point(ts: Long) = TrackPointEntity(
        sessionId = 1L,
        timestampMillis = ts,
        latitude = 18.5,
        longitude = 73.8,
        altitudeMeters = 550.0,
        speedKmH = 10.0
    )

    @Test
    fun enqueue_signalsFlushAtThreshold_andRetryRespectsCooldown() {
        val buffer = TrackPointBatchBuffer(flushThreshold = 3, retryIntervalMs = 10_000L)
        assertFalse(buffer.enqueue(point(1L)))
        assertFalse(buffer.enqueue(point(2L)))
        assertTrue(buffer.enqueue(point(3L)))
        assertEquals(3, buffer.pendingCount())

        assertTrue(buffer.shouldRetryFlush(nowMillis = 20_000L))
        assertFalse(buffer.shouldRetryFlush(nowMillis = 25_000L))
        assertTrue(buffer.shouldRetryFlush(nowMillis = 30_000L))
    }

    @Test
    fun flush_restoresFailedBatchAtFrontInOriginalOrder() = runBlocking {
        val buffer = TrackPointBatchBuffer(flushThreshold = 2)
        buffer.enqueue(point(10L))
        buffer.enqueue(point(20L))

        var capturedError: Throwable? = null
        buffer.flush(
            persist = { throw IllegalStateException("disk busy") },
            onError = { capturedError = it }
        )
        assertTrue(capturedError is IllegalStateException)
        assertEquals(2, buffer.pendingCount())

        buffer.enqueue(point(30L))
        val savedTimestamps = mutableListOf<Long>()
        buffer.flush(persist = { batch ->
            savedTimestamps.addAll(batch.map { it.timestampMillis })
            true
        })

        assertEquals(0, buffer.pendingCount())
        assertEquals(listOf(10L, 20L, 30L), savedTimestamps)
    }
}
