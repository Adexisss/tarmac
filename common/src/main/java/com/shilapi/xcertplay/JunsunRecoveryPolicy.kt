package com.shilapi.xcertplay

import android.content.Context

/** Optional admission/state for the host's existing scheduler. This class never schedules a task. */
internal class JunsunRecoveryPolicy {
    enum class State { CONNECTING, ACTIVE, INACTIVE, WAITING_RECONNECT, STOPPING, STOPPED_BY_USER, BLOCKED }
    data class Retry(val reason: String, val dueUptimeMillis: Long, val waitsForBluetooth: Boolean)

    val startupBudget = WirelessStartupRetryBudget()
    var reconnectAttempts = 0
    var startupStopped = false
    var state = State.CONNECTING
        private set
    var pending: Retry? = null
        private set
    var firstFrameAt: Long? = null
    private var phoneReturnUsed = false
    private var phoneProbe = false
    private var owner: Any? = null
    private var releaseOwner: (() -> Unit)? = null
    private var cancelRetry: (() -> Unit)? = null
    val terminal: Boolean get() = state == State.BLOCKED || state == State.STOPPED_BY_USER

    fun bind(next: Any, cancelRetry: () -> Unit = {}, release: () -> Unit) {
        if (owner !== next) releaseOwner?.invoke()
        owner = next
        releaseOwner = release
        this.cancelRetry = cancelRetry
    }

    fun owns(candidate: Any) = owner === candidate

    fun queued(retry: Retry): Boolean {
        if (terminal || state == State.ACTIVE) return false
        pending = retry; state = State.WAITING_RECONNECT
        return true
    }
    fun consumeRetry(keepActive: Boolean = false) { if (!terminal) { pending = null; state = if (keepActive) State.ACTIVE else State.CONNECTING } }
    fun starting() { if (!terminal) { firstFrameAt = null; state = State.CONNECTING } }
    fun tearingDown() { if (!terminal) state = State.STOPPING }
    fun active() {
        if (terminal) return
        pending = null
        cancelRetry?.invoke()
        state = State.ACTIVE
    }
    fun lost() { if (!terminal) { firstFrameAt = null; state = if (pending != null) State.WAITING_RECONNECT else State.INACTIVE } }

    /** A phone-return probe gets one attempt, not a new five-attempt budget. */
    fun failure(permanent: Boolean): Boolean {
        if (terminal) return true
        if (permanent || phoneProbe) {
            if (permanent) { pending = null; cancelRetry?.invoke(); startupStopped = true }
            state = if (permanent) State.BLOCKED else State.INACTIVE
            phoneProbe = false
            return true
        }
        lost()
        return false
    }

    fun exhausted() { if (!terminal) state = State.INACTIVE }

    fun phoneReturned(): Boolean {
        if (state != State.INACTIVE || pending != null || phoneReturnUsed) return false
        phoneReturnUsed = true
        phoneProbe = true
        state = State.CONNECTING
        return true
    }

    fun stable() { if (!terminal) { reconnectAttempts = 0; phoneProbe = false; phoneReturnUsed = false } }
    fun manualRetry() { phoneProbe = false; phoneReturnUsed = false; startupStopped = false; state = State.CONNECTING }
    fun stopping(user: Boolean = false) {
        releaseOwner?.invoke()
        pending = null
        state = if (user) State.STOPPED_BY_USER else State.STOPPING
    }
}

internal object JunsunRecoverySettings {
    private fun prefs(context: Context) = context.getSharedPreferences("junsun_recovery", Context.MODE_PRIVATE)
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun save(context: Context, enabled: Boolean) { prefs(context).edit().putBoolean("enabled", enabled).apply() }
    fun automaticStartBlocked(context: Context) = enabled(context) && prefs(context).getBoolean("user_stopped", false)
    fun stopEpoch(context: Context) = prefs(context).getLong("stop_epoch", 0L)
    fun explicitConnect(context: Context) {
        if (enabled(context)) prefs(context).edit().putBoolean("user_stopped", false).apply()
    }
    fun userStop(context: Context) {
        JunsunRecoveryDiagnostics.ended(JunsunRecoveryDiagnostics.End.USER_DISCONNECT)
        if (!enabled(context) && CarPlayBackgroundSession.recoveryPolicy == null) return
        prefs(context).edit().putBoolean("user_stopped", true).putLong("stop_epoch", stopEpoch(context) + 1L).commit()
        JunsunStartGate.cancel()
        CarPlayBackgroundSession.recoveryPolicy?.stopping(user = true)
    }
}

/** Fixed categories only: no phone names/addresses, exception messages, SSIDs, payloads or credentials. */
internal object JunsunRecoveryDiagnostics {
    enum class Source { LAUNCHER, BOOT, CAR_START, BLUETOOTH, WARM_RESUME, MANUAL }
    enum class Reason { NONE, STARTUP, SESSION_ENDED, TRANSPORT, PHONE_RETURN, CONFIGURATION }
    enum class End { NONE, SESSION_ENDED, TRANSPORT, STARTUP_FAILURE, WIFI_RESET_REQUIRED, USER_DISCONNECT, SHUTDOWN }
    const val EXTRA_SOURCE = "tarmac.recovery.source"
    var source = Source.LAUNCHER
        private set
    var attempt = 0
        private set
    private var reconnect = Reason.NONE
    private var end = End.NONE
    private var resumed = false
    private var sessionToken: Any? = null
    private var sessionAttempt = 0
    private var sessions = 0
    private var sessionEnd = End.NONE
    private var previousSessionEnd = End.NONE
    var metrics: com.shilapi.xcertplay.orchestration.RecoveryTiming? = null
        private set
    fun launched(value: Source) { source = value }
    fun opened(value: Source) { source = value; resumed = false }
    fun resumed() { resumed = true }
    fun attempt(token: Any = sessionToken ?: Any()) {
        if (sessionToken !== token) {
            previousSessionEnd = sessionEnd
            sessionEnd = End.NONE
            sessionToken = token
            sessionAttempt = 0
            sessions++
            if (source != Source.WARM_RESUME) reconnect = Reason.NONE
        }
        attempt++
        sessionAttempt++
        metrics = com.shilapi.xcertplay.orchestration.RecoveryTiming()
    }
    fun reconnect(value: Reason) { reconnect = value }
    fun ended(value: End) { end = value; sessionEnd = value }
    fun shutdown() { if (sessionEnd == End.NONE) ended(End.SHUTDOWN) }
    fun report(context: Context): String = buildString {
        val selected = CarPlayBackgroundSession.recoveryPolicy != null
        appendLine("Recovery: profile=${if (selected) "JUNSUN_V1_PLUS" else "OFF"} savedForNextConnection=${JunsunRecoverySettings.enabled(context)}")
        appendLine("Recovery: launch=$source resumed=$resumed state=${CarPlayBackgroundSession.recoveryState()} attempt=$attempt reconnect=$reconnect end=$end")
        appendLine("Recovery counters: processAttempts=$attempt processSessions=$sessions sessionAttempt=$sessionAttempt sessionEnd=$sessionEnd previousSessionEnd=$previousSessionEnd")
        append("Recovery timing: ${metrics?.report() ?: "bluetoothWaitMs=unknown wifiWaitMs=unknown firstFrameMs=unknown"}")
    }
}
