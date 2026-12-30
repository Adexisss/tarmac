package com.shilapi.xcertplay

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.shilapi.xcertplay.airplay.*
import com.shilapi.xcertplay.network.WirelessStartupFailure
import com.shilapi.xcertplay.transport.BluetoothLinkCheck
import com.shilapi.xcertplay.orchestration.*
import java.lang.ref.WeakReference
import java.net.Socket

/** All event injection, test doubles and developer UI live in the simulation source set. */
class JunsunSimulationApplication : Application(), HostControllerFactoryOwner {
    override val hostControllerFactory = HostControllerFactory { input -> SimulatedController(input) }
    override fun onCreate() {
        super.onCreate()
        SimulationRuntime.application = this
        AirPlayPersistence.saveMfiTarget(this, MfiTarget.USB_CH341)
        AirPlayPersistence.saveWirelessEnabled(this, true)
        AirPlayPersistence.saveLocationReportingEnabled(this, false)
        AirPlayPersistence.saveWirelessHotspotMode(this, WirelessHotspotMode.WIFI_P2P)
        DiPlayPreferences.saveAutoConnect(this, false)
        DiPlayPreferences.savePhone(this, "02:00:00:00:00:01", "SIMULATED PHONE")
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, state: Bundle?) { if (a is CarPlayHostActivity) SimulationRuntime.host = WeakReference(a) }
            override fun onActivityResumed(a: Activity) { if (a is CarPlayHostActivity) SimulationRuntime.host = WeakReference(a) }
            override fun onActivityDestroyed(a: Activity) { if (SimulationRuntime.host.get() === a) SimulationRuntime.host.clear() }
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, state: Bundle) {}
        })
    }
}

internal class SimulatedController(input: HostControllerInput) : CarPlayController(
    input.context, input.config, input.display, input.identity,
    input.pairings, input.listener, input.media, input.report,
) {
    private val display = input.display
    private val identity = input.identity
    private val media = input.media
    var callbacks = input.listener
    var reporter = input.report
    private var synthetic: AirPlaySession? = null
    private var simulatedClosed = false
    override fun start() {
        // Never start the production controller, sockets, MFi or Bluetooth transport.
        SimulationRuntime.controller = this
        SimulationRuntime.starts++
        SimulationRuntime.record("CONTROLLER_START (synthetic transport)")
    }
    override fun attachUi(listener: AirPlaySessionListener, reportStatus: (CarPlayStatus) -> Unit) {
        super.attachUi(listener, reportStatus)
        callbacks = listener
        reporter = reportStatus
        SimulationRuntime.record("ADOPT_CALLBACKS")
    }
    override fun activeAirPlaySession(): AirPlaySession? = synthetic
    fun active() {
        val session = synthetic ?: AirPlaySession(Socket(), display, identity,
            PairingStore(), null, object : AirPlaySessionListener {}, media).also { synthetic = it }
        callbacks.onSessionActive(session)
    }
    fun ended() {
        synthetic?.let { callbacks.onSessionEnded(it); it.close() }
            ?: callbacks.onTransportError("SIMULATED session ended")
        synthetic = null
    }
    fun frame() { synthetic?.let(callbacks::onVideoFrameRendered) }
    override fun close() {
        if (!simulatedClosed) {
            simulatedClosed = true
            synthetic?.close()
            synthetic = null
            SimulationRuntime.closes++
            if (SimulationRuntime.controller === this) SimulationRuntime.controller = null
            SimulationRuntime.record("CONTROLLER_CLOSE")
        }
        super.close() // releases ordinary controller executors even though start() was suppressed
    }
}

internal enum class SimulationEvent {
    COLD_BOOT, ACC_OFF, ACC_ON, SLEEP, WAKE_UP, BLUETOOTH_CONNECTED, BLUETOOTH_DISCONNECTED,
    WIFI_READY, WIFI_LOST, HOTSPOT_UNAVAILABLE, PHONE_OUT_OF_RANGE, PHONE_RETURNED,
    SESSION_ACTIVE, SESSION_ENDED, TRANSPORT_ERROR, FIRST_VIDEO_FRAME_RENDERED,
    REVERSE_CAMERA_ON, REVERSE_CAMERA_OFF, ACTIVITY_RECREATION, MANUAL_DISCONNECT,
    PERMANENT_STARTUP_FAILURE, TEMPORARY_STARTUP_FAILURE, DELAYED_BLUETOOTH_INITIALIZATION,
    DELAYED_WIFI_INITIALIZATION, RAPID_CONNECTION_LOSS,
}

// The words CarPlayController reports for these typed failures, so the host screen takes its real path.
private const val PERMANENT_FAILURE_MESSAGE =
    "Android Bluetooth on this head unit ${BluetoothLinkCheck.NO_SOCKETS_MARK}: its Bluetooth service has no socket manager (simulated)"
private const val TEMPORARY_FAILURE_MESSAGE = "No AirPlay TCP after CarPlay StartSession (simulated)"

internal object SimulationRuntime {
    lateinit var application: Application
    var host = WeakReference<CarPlayHostActivity>(null)
    var controller: SimulatedController? = null
    var starts = 0
    var closes = 0
    var bluetooth = false
    var wifi = false
    var sleeping = false
    var reverse = false
    var lastLoss = "NONE"
    var sessionSince: Long? = null
    private val history = ArrayDeque<String>()
    private val handler = Handler(Looper.getMainLooper())
    private var delayedEpoch = 0
    fun record(text: String) {
        history.addLast("${SystemClock.uptimeMillis()} $text")
        while (history.size > 200) history.removeFirst()
        android.util.Log.i("JunsunSimulation", text)
    }
    fun connect() {
        JunsunRecoverySettings.explicitConnect(application)
        record("EXPLICIT_CONNECT")
        application.startActivity(Intent(application, CarPlayHostActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    fun profile(enabled: Boolean) {
        JunsunRecoverySettings.save(application, enabled)
        record("PROFILE_FOR_NEXT_SESSION=$enabled")
    }
    fun dispatch(event: SimulationEvent) {
        check(Looper.myLooper() == Looper.getMainLooper())
        record(event.name)
        val c = controller
        when (event) {
            SimulationEvent.COLD_BOOT -> {
                delayedEpoch++; handler.removeCallbacksAndMessages(null)
                CarPlayBackgroundSession.stop { handler.post {
                    sessionSince = null; sleeping = false; bluetooth = false; wifi = false
                    if (!JunsunRecoverySettings.automaticStartBlocked(application)) connect()
                    else record("COLD_BOOT respects persisted manual disconnect")
                } }
            }
            SimulationEvent.ACC_OFF, SimulationEvent.SLEEP -> { sleeping = true; lose(event, c) }
            SimulationEvent.ACC_ON, SimulationEvent.WAKE_UP -> { sleeping = false; record("APP_WAKE (no vendor broadcast)") }
            SimulationEvent.BLUETOOTH_CONNECTED -> bluetooth = true
            SimulationEvent.BLUETOOTH_DISCONNECTED, SimulationEvent.PHONE_OUT_OF_RANGE -> { bluetooth = false; lose(event, c) }
            SimulationEvent.WIFI_READY -> wifi = true
            SimulationEvent.WIFI_LOST -> { wifi = false; lose(event, c) }
            SimulationEvent.PHONE_RETURNED -> {
                bluetooth = true
                host.get()?.requestJunsunPhoneReturn()
            }
            SimulationEvent.SESSION_ACTIVE -> { c?.active(); if (CarPlayBackgroundSession.active) sessionSince = SystemClock.elapsedRealtime() }
            SimulationEvent.SESSION_ENDED -> { c?.ended(); sessionSince = null; lastLoss = event.name }
            SimulationEvent.TRANSPORT_ERROR -> lose(event, c)
            SimulationEvent.FIRST_VIDEO_FRAME_RENDERED -> c?.frame()
            SimulationEvent.REVERSE_CAMERA_ON -> { reverse = true; cameraOverlay(true); record("APP_CAMERA_OVERLAY_ON (session retained)") }
            SimulationEvent.REVERSE_CAMERA_OFF -> { reverse = false; cameraOverlay(false); record("APP_CAMERA_OVERLAY_OFF") }
            SimulationEvent.ACTIVITY_RECREATION -> host.get()?.recreate()
            SimulationEvent.MANUAL_DISCONNECT -> {
                delayedEpoch++; handler.removeCallbacksAndMessages(null)
                JunsunRecoverySettings.userStop(application)
                CarPlayBackgroundSession.stop()
                sessionSince = null
                lastLoss = event.name
            }
            SimulationEvent.PERMANENT_STARTUP_FAILURE -> { lastLoss=event.name; c?.reporter?.invoke(CarPlayStatus.Failed(PERMANENT_FAILURE_MESSAGE, startupFailure = WirelessStartupFailure.BLUETOOTH_UNUSABLE)) }
            SimulationEvent.TEMPORARY_STARTUP_FAILURE, SimulationEvent.HOTSPOT_UNAVAILABLE -> { lastLoss=event.name; c?.reporter?.invoke(CarPlayStatus.Failed(TEMPORARY_FAILURE_MESSAGE, startupFailure = WirelessStartupFailure.FIRST_TCP_TIMEOUT)) }
            SimulationEvent.DELAYED_BLUETOOTH_INITIALIZATION -> delayed(true)
            SimulationEvent.DELAYED_WIFI_INITIALIZATION -> delayed(false)
            SimulationEvent.RAPID_CONNECTION_LOSS -> repeat(10) { lose(event, c) }
        }
    }
    private fun lose(event: SimulationEvent, c: SimulatedController?) {
        lastLoss = event.name; sessionSince = null
        c?.callbacks?.onTransportError("SIMULATED ${event.name}")
    }
    private fun delayed(bt: Boolean) {
        if (bt) bluetooth = false else wifi = false
        val epoch = delayedEpoch
        handler.postDelayed({ if (epoch == delayedEpoch) dispatch(if (bt) SimulationEvent.BLUETOOTH_CONNECTED else SimulationEvent.WIFI_READY) }, 5000)
    }
    private fun cameraOverlay(show: Boolean) {
        val activity = host.get() ?: return
        val root = activity.window.decorView as? android.view.ViewGroup ?: return
        root.findViewWithTag<android.view.View>("junsun_sim_reverse")?.let(root::removeView)
        if (show) root.addView(android.widget.TextView(activity).apply {
            tag = "junsun_sim_reverse"
            text = "SIMULATED REVERSE CAMERA\nApp overlay only — no MCU / camera input"
            gravity = android.view.Gravity.CENTER
            textSize = 22f
            setBackgroundColor(DiPlayPalette.DARK.background)
            setTextColor(DiPlayPalette.DARK.primaryText)
            AppType.apply(this, AppType.Weight.SEMIBOLD)
        }, android.view.ViewGroup.LayoutParams(-1,-1))
    }
    fun snapshot(): String {
        val h = host.get()
        fun value(name: String): Any? = h?.let { runCatching { CarPlayHostActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.get(it) }.getOrNull() }
        val budget = value("startupRetryBudget") as? WirelessStartupRetryBudget
        return buildString {
            appendLine("JUNSUN SIMULATION — synthetic events; no CarPlay authentication")
            appendLine("profileSaved=${JunsunRecoverySettings.enabled(application)} state=${CarPlayBackgroundSession.recoveryState()} active=${CarPlayBackgroundSession.active}")
            appendLine("Bluetooth=$bluetooth Wi-Fi=$wifi sleep=$sleeping reverseCamera=$reverse")
            appendLine("owner=${h?.let { if (CarPlayBackgroundSession.isOwner(it)) System.identityHashCode(it) else "retired" }} generation=${value("restartGeneration")}")
            appendLine("reconnect=${value("reconnectAttempts")} startupRetries=${budget?.retries} startupBudgetRemaining=${budget?.let { (5-it.retries).coerceAtLeast(0) }}")
            val due = if (value("reconnectScheduled") == true) (value("reconnectDueUptimeMillis") as? Long)?.let { (it-SystemClock.uptimeMillis()).coerceAtLeast(0) } else null
            appendLine("lastLoss=$lastLoss nextAttemptMs=${due ?: "none"}")
            appendLine("manualDisconnect=${JunsunRecoverySettings.automaticStartBlocked(application)} sessionAgeMs=${sessionSince?.let { SystemClock.elapsedRealtime()-it } ?: "none"}")
            appendLine("controllerStarts=$starts closes=$closes live=${starts-closes} historyBound=200")
            appendLine("--- Event history ---")
            history.reversed().forEach(::appendLine)
        }
    }
}

class JunsunSimulationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val command = intent.getStringExtra("event") ?: return
        when (command) {
            "CONNECT" -> SimulationRuntime.connect()
            "PROFILE_ON" -> SimulationRuntime.profile(true)
            "PROFILE_OFF" -> SimulationRuntime.profile(false)
            "SNAPSHOT" -> android.util.Log.i("JunsunSimulation", SimulationRuntime.snapshot())
            else -> SimulationEvent.entries.firstOrNull { it.name == command }?.let(SimulationRuntime::dispatch)
        }
        resultCode = Activity.RESULT_OK
    }
}
