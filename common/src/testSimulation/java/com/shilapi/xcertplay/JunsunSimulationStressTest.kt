package com.shilapi.xcertplay

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Button
import com.shilapi.xcertplay.airplay.AirPlayIdentity
import com.shilapi.xcertplay.media.AndroidMediaSink
import com.shilapi.xcertplay.orchestration.MfiTarget
import java.lang.ref.WeakReference
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.util.concurrent.PausedExecutorService
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

/** Host callback/ownership tests. Android lifecycle and rendering have separate instrumentation tests. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [29], application = JunsunSimulationApplication::class)
@LooperMode(LooperMode.Mode.PAUSED)
class JunsunSimulationStressTest(private val enhanced: Boolean) {
    private val app get() = RuntimeEnvironment.getApplication()
    private val hosts = mutableListOf<CarPlayHostActivity>()
    private val controllers = mutableSetOf<SimulatedController>()
    private val sinks = mutableSetOf<AndroidMediaSink>()
    private val sizeClass = Class.forName("com.shilapi.xcertplay.CarPlayHostActivity\$DisplaySize")
    @Before fun setup() {
        CarPlayBackgroundSession.clear(); JunsunStartGate.cancel()
        app.getSharedPreferences("junsun_recovery", Context.MODE_PRIVATE).edit().clear().putBoolean("enabled", enhanced).commit()
        SimulationRuntime.application = app
        SimulationRuntime.starts = 0; SimulationRuntime.closes = 0; SimulationRuntime.controller = null
    }
    private fun host(start: Boolean = true): CarPlayHostActivity {
        val h = Robolectric.buildActivity(CarPlayHostActivity::class.java).get()
        hosts += h; SimulationRuntime.host = WeakReference(h)
        h.setTheme(android.R.style.Theme_Material_NoActionBar)
        field<ExecutorService>(h, "teardownExecutor").shutdownNow()
        set(h, "teardownExecutor", PausedExecutorService())
        set(h, "airPlayIdentity", AirPlayIdentity.generate())
        set(h, "mfiTarget", MfiTarget.USB_CH341)
        set(h, "wirelessEnabled", true)
        set(h, "wirelessPermissionsReady", true)
        set(h, "microphonePermissionResolved", true)
        set(h, "startupRetryButton", Button(h))
        val size = sizeClass.getDeclaredConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1280, 720)
        set(h, "activeDisplaySize", size)
        if (start) h.javaClass.getDeclaredMethod("startCarPlay", sizeClass).apply { isAccessible = true }.invoke(h, size)
        track(h)
        return h
    }
    private fun track(h: CarPlayHostActivity) {
        field<SimulatedController?>(h, "controller")?.let(controllers::add)
        field<AndroidMediaSink?>(h, "sink")?.let(sinks::add)
    }
    private fun event(e: SimulationEvent) { SimulationRuntime.dispatch(e); shadowOf(Looper.getMainLooper()).idle() }
    private fun active() = event(SimulationEvent.SESSION_ACTIVE)
    private fun advance(h: CarPlayHostActivity, millis: Long = 31_000) {
        track(h)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
        field<PausedExecutorService>(h, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        track(h)
        assertTrue("Only one transport may remain live", SimulationRuntime.starts-SimulationRuntime.closes in 0..1)
    }
    private fun retire() {
        hosts.forEach { h ->
            track(h)
            field<AtomicBoolean>(h,"shuttingDown").set(true)
            field<Handler>(h,"mainHandler").removeCallbacksAndMessages(null)
            field<ExecutorService>(h,"teardownExecutor").shutdownNow()
            field<ExecutorService>(h,"airPlayCommandExecutor").shutdownNow()
        }
        controllers.forEach { it.close(); CarPlayMediaKeys.detach(it) }
        sinks.forEach { it.close() }
        hosts.clear(); controllers.clear(); sinks.clear()
        SimulationRuntime.host.clear(); SimulationRuntime.controller=null
        CarPlayBackgroundSession.clear(); JunsunStartGate.cancel()
        app.getSharedPreferences("junsun_recovery",Context.MODE_PRIVATE).edit().clear().putBoolean("enabled",enhanced).commit()
    }
    @After fun cleanup() { retire(); assertEquals("Every created transport must be closed", SimulationRuntime.starts, SimulationRuntime.closes) }
    private fun lossCycles(count: Int, loss: SimulationEvent, returned: SimulationEvent) {
        val h = host(); active()
        repeat(count) {
            val before = SimulationRuntime.starts
            event(loss); event(returned)
            assertTrue(field(h,"reconnectScheduled"))
            advance(h)
            assertEquals("One retry per loss cycle", before+1, SimulationRuntime.starts)
            active()
        }
    }
    @Test fun A_sleepWake100() = lossCycles(100,SimulationEvent.SLEEP,SimulationEvent.WAKE_UP)
    @Test fun B_wifiLossReturn100() = lossCycles(100,SimulationEvent.WIFI_LOST,SimulationEvent.WIFI_READY)
    @Test fun C_phoneReturn100() {
        repeat(100) {
            val h=host(); exhaust(h)
            val before=SimulationRuntime.starts
            repeat(3) { event(SimulationEvent.PHONE_RETURNED) }
            advance(h,1)
            assertEquals(if(enhanced) before+1 else before,SimulationRuntime.starts)
            assertEquals(5,field<WirelessStartupRetryBudget>(h,"startupRetryBudget").retries)
            retire()
        }
    }
    private fun adopt(old: CarPlayHostActivity): CarPlayHostActivity {
        val next=host(false)
        assertTrue(ReflectionHelpers.callInstanceMethod<Boolean>(next,"adoptBackgroundSession"))
        assertFalse(CarPlayBackgroundSession.isOwner(old)); assertTrue(CarPlayBackgroundSession.isOwner(next))
        track(next)
        return next
    }
    @Test fun D_activityHandoffDuringReconnect50() {
        repeat(50) {
            val old=host(); event(SimulationEvent.TEMPORARY_STARTUP_FAILURE)
            val stale=SimulationRuntime.controller!!.reporter
            val next=adopt(old)
            assertEquals(enhanced,field<Boolean>(next,"reconnectScheduled"))
            val before=SimulationRuntime.starts
            stale(CarPlayStatusForStress.failure())
            advance(next)
            assertEquals(if(enhanced) before+1 else before,SimulationRuntime.starts)
            retire()
        }
    }
    @Test fun E_reverseCamera50() {
        host(); active(); val before=SimulationRuntime.starts
        repeat(50) {
            event(SimulationEvent.REVERSE_CAMERA_ON); assertTrue(SimulationRuntime.reverse)
            event(SimulationEvent.REVERSE_CAMERA_OFF); assertFalse(SimulationRuntime.reverse)
            assertTrue(CarPlayBackgroundSession.active); assertEquals(before,SimulationRuntime.starts)
        }
    }
    @Test fun F_simultaneousBluetoothWifi100() {
        val h=host(); active()
        repeat(100) {
            val before=SimulationRuntime.starts
            event(SimulationEvent.BLUETOOTH_DISCONNECTED); event(SimulationEvent.WIFI_LOST)
            event(SimulationEvent.BLUETOOTH_CONNECTED); event(SimulationEvent.WIFI_READY)
            advance(h)
            assertEquals(before+1,SimulationRuntime.starts); active()
        }
    }
    @Test fun G_manualDisconnect50() {
        repeat(50) {
            val h=host(); event(SimulationEvent.TRANSPORT_ERROR)
            val late=SimulationRuntime.controller!!.callbacks
            event(SimulationEvent.MANUAL_DISCONNECT)
            advance(h,120_000)
            val before=SimulationRuntime.starts
            late.onTransportError("SIMULATED late callback")
            event(SimulationEvent.PHONE_RETURNED); event(SimulationEvent.WIFI_READY)
            if (enhanced) event(SimulationEvent.COLD_BOOT)
            advance(h,120_000)
            assertEquals(before,SimulationRuntime.starts)
            assertEquals(enhanced,JunsunRecoverySettings.automaticStartBlocked(app))
            retire()
        }
    }
    @Test fun H_shortUnstableSessions50() {
        val h=host()
        repeat(50) { cycle ->
            active(); event(SimulationEvent.FIRST_VIDEO_FRAME_RENDERED)
            event(SimulationEvent.SESSION_ENDED)
            assertEquals(if(enhanced) cycle+1 else 1,field<Int>(h,"reconnectAttempts"))
            advance(h)
        }
    }
    private fun exhaust(h:CarPlayHostActivity) {
        repeat(5) { event(SimulationEvent.TEMPORARY_STARTUP_FAILURE); advance(h) }
        event(SimulationEvent.TEMPORARY_STARTUP_FAILURE)
        assertTrue(field(h,"startupRetryStopped"))
        assertFalse(field(h,"reconnectScheduled"))
    }
    @Test fun I_retryBudgetExhaustion50() {
        repeat(50) {
            val h=host(); exhaust(h); val before=SimulationRuntime.starts
            repeat(10) { event(SimulationEvent.TEMPORARY_STARTUP_FAILURE) }
            advance(h,600_000)
            assertEquals(before,SimulationRuntime.starts)
            assertEquals(5,field<WirelessStartupRetryBudget>(h,"startupRetryBudget").retries)
            retire()
        }
    }
    @Test fun J_adoptRecoveredSessionWithPendingReconnect50() {
        repeat(50) {
            val old=host(); event(SimulationEvent.TRANSPORT_ERROR); active()
            val before=SimulationRuntime.starts
            val next=adopt(old); advance(next)
            assertEquals(before,SimulationRuntime.starts)
            assertTrue(CarPlayBackgroundSession.active)
            assertFalse(field(next,"reconnectScheduled"))
            retire()
        }
    }
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="profile={0}")
        fun parameters()=listOf(arrayOf(false),arrayOf(true))
    }
    private fun set(h:Any,name:String,value:Any)=ReflectionHelpers.setField(h,name,value)
    private fun <T> field(h:Any,name:String):T=ReflectionHelpers.getField(h,name)
}

private object CarPlayStatusForStress {
    fun failure()=com.shilapi.xcertplay.orchestration.CarPlayStatus.Failed("SIMULATED stale failure")
}
