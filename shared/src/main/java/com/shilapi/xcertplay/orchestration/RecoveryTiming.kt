package com.shilapi.xcertplay.orchestration

import android.os.SystemClock

/** Per-attempt, monotonic timing only. Retired controllers retain their own instance. */
class RecoveryTiming(private val now: () -> Long = SystemClock::elapsedRealtime) {
    private var started = now()
    private var bluetooth: Long? = null
    private var wifi: Long? = null
    private var firstFrame: Long? = null
    private var generation = 0
    @Synchronized fun beginAttempt() {
        generation++
        started = now(); bluetooth = null; wifi = null; firstFrame = null
    }
    fun <T> bluetoothWait(action: () -> T): T {
        val before = now()
        val attempt = synchronized(this) { generation }
        return try { action() } finally { synchronized(this) {
            if (attempt == generation) bluetooth = (bluetooth ?: 0L) + (now() - before).coerceAtLeast(0)
        } }
    }
    fun <T> wifiWait(action: () -> T): T {
        val before = now()
        val attempt = synchronized(this) { generation }
        return try { action() } finally { synchronized(this) {
            if (attempt == generation) wifi = (now() - before).coerceAtLeast(0)
        } }
    }
    @Synchronized fun rendered() { if (firstFrame == null) firstFrame = (now() - started).coerceAtLeast(0) }
    @Synchronized fun report() = "bluetoothWaitMs=${bluetooth ?: "unknown"} wifiWaitMs=${wifi ?: "unknown"} firstFrameMs=${firstFrame ?: "unknown"}"
}
