package com.shilapi.xcertplay

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Button
import com.shilapi.xcertplay.airplay.AirPlayIdentity
import com.shilapi.xcertplay.airplay.AirPlaySession
import com.shilapi.xcertplay.airplay.AirPlaySessionListener
import com.shilapi.xcertplay.media.AndroidMediaSink
import com.shilapi.xcertplay.media.CarPlayNowPlaying
import com.shilapi.xcertplay.network.WirelessStartupFailure
import com.shilapi.xcertplay.orchestration.CarPlayController
import com.shilapi.xcertplay.orchestration.CarPlayStatus
import com.shilapi.xcertplay.orchestration.MfiTarget
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.MockedConstruction
import org.mockito.Mockito.*
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.util.concurrent.PausedExecutorService
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/** These expectations are run against the original host first, then against OFF/ON. No real transport. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "en")
@LooperMode(LooperMode.Mode.PAUSED)
class JunsunRecoveryRegressionTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val hosts = mutableListOf<CarPlayHostActivity>()
    private val sinks = mutableListOf<AndroidMediaSink>()
    private lateinit var construction: MockedConstruction<CarPlayController>
    private val sizeClass = Class.forName("com.shilapi.xcertplay.CarPlayHostActivity\$DisplaySize")
    private val phone = "11:22:33:44:55:66"

    @Before fun setup() {
        JunsunStartGate.cancel()
        CarPlayBackgroundSession.clear()
        app.getSharedPreferences("junsun_recovery", Context.MODE_PRIVATE).edit().clear().putBoolean("enabled", true).commit()
        app.getSharedPreferences("diplay_phone_wake", Context.MODE_PRIVATE).edit().clear().commit()
        DiPlayPreferences.savePhone(app, phone, "Test phone")
        DiPlayPreferences.saveConnectOnPhoneBluetooth(app, true)
        AirPlayPersistence.saveMfiTarget(app, MfiTarget.USB_CH341)
        AirPlayPersistence.saveLocationReportingEnabled(app, false)
        construction = mockConstruction(CarPlayController::class.java) { c, _ ->
            `when`(c.nowPlayingSnapshot()).thenReturn(CarPlayNowPlaying())
            `when`(c.awaitClosed(anyLong())).thenReturn(true)
        }
    }

    @After fun cleanup() {
        JunsunStartGate.cancel()
        hosts.forEach {
            field<AtomicBoolean>(it, "shuttingDown").set(true)
            field<Handler>(it, "mainHandler").removeCallbacksAndMessages(null)
            field<ExecutorService>(it, "teardownExecutor").shutdownNow()
            field<ExecutorService>(it, "airPlayCommandExecutor").shutdownNow()
            field<AndroidMediaSink?>(it, "sink")?.let(sinks::add)
        }
        construction.constructed().forEach { CarPlayMediaKeys.detach(it) }
        sinks.distinct().forEach { it.close() }
        CarPlayBackgroundSession.clear()
        app.getSharedPreferences("junsun_recovery", Context.MODE_PRIVATE).edit().clear().commit()
        construction.close()
    }

    private fun host(start: Boolean = true, intent: Intent? = null): CarPlayHostActivity {
        val h = if (intent == null) Robolectric.buildActivity(CarPlayHostActivity::class.java).get()
            else Robolectric.buildActivity(CarPlayHostActivity::class.java, intent).get()
        hosts += h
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
            .apply { isAccessible = true }.newInstance(800, 480)
        set(h, "activeDisplaySize", size)
        if (start) h.javaClass.getDeclaredMethod("startCarPlay", sizeClass).apply { isAccessible = true }.invoke(h, size)
        return h
    }

    private fun report(h: CarPlayHostActivity, status: CarPlayStatus) {
        val reporter = ReflectionHelpers.callInstanceMethod<(CarPlayStatus) -> Unit>(h, "createStatusReporter",
            from(Int::class.javaPrimitiveType, field<Int>(h, "restartGeneration")))
        reporter(status)
    }

    private fun listener(h: CarPlayHostActivity) = ReflectionHelpers.callInstanceMethod<AirPlaySessionListener>(
        h, "createSessionListener", from(Int::class.javaPrimitiveType, field<Int>(h, "restartGeneration")))

    private fun exhaust(h: CarPlayHostActivity) {
        for (delay in listOf(2L, 4L, 8L, 16L, 30L)) {
            report(h, CarPlayStatus.Failed("test timeout", startupFailure = WirelessStartupFailure.FIRST_TCP_TIMEOUT))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(delay))
            field<AndroidMediaSink?>(h, "sink")?.let(sinks::add)
            field<PausedExecutorService>(h, "teardownExecutor").runAll()
            shadowOf(Looper.getMainLooper()).idle()
        }
        report(h, CarPlayStatus.Failed("test timeout", startupFailure = WirelessStartupFailure.FIRST_TCP_TIMEOUT))
        assertTrue(field(h, "startupRetryStopped"))
    }

    private fun acl() = Intent(BluetoothDevice.ACTION_ACL_CONNECTED).putExtra(
        BluetoothDevice.EXTRA_DEVICE, BluetoothAdapter.getDefaultAdapter().getRemoteDevice(phone))

    @Test fun exhaustedRetainedSessionAcceptsOneSelectedPhoneReturn() {
        val h = host()
        exhaust(h)
        assertTrue(CarPlayBackgroundSession.hasSession())
        assertFalse(CarPlayBackgroundSession.active)
        PhoneBluetoothReceiver().onReceive(app, acl())
        assertTrue("The existing owner must schedule one recovery, not ignore the retained slot", field(h, "reconnectScheduled"))
    }

    @Test fun warmResumeWithoutSessionRequestsConnectWhenEnabled() {
        warmResume(expectLaunch = true)
    }

    @Test fun profileOffKeepsOriginalWarmResume() {
        JunsunRecoverySettings.save(app, false)
        warmResume(expectLaunch = false)
    }

    private fun warmResume(expectLaunch: Boolean) {
        DiPlayPreferences.saveAutoConnect(app, false)
        AirPlayPersistence.saveWirelessHotspotMode(app, com.shilapi.xcertplay.orchestration.WirelessHotspotMode.WIFI_P2P)
        val ui = Robolectric.buildActivity(DiPlayActivity::class.java).create().start().resume()
        try {
            while (shadowOf(ui.get()).nextStartedActivity != null) { }
            ui.pause().stop()
            DiPlayPreferences.saveAutoConnect(app, true)
            DiPlayPreferences.saveDefaultConnectionMode(app, DefaultConnectionMode.WIRELESS)
            ui.start().resume()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Only the enhanced profile admits warm connect", expectLaunch, shadowOf(ui.get()).nextStartedActivity != null)
        } finally { ui.pause().stop().destroy(); DiPlayPreferences.saveAutoConnect(app, false) }
    }

    @Test fun adoptionPreservesExhaustedRetryBudget() {
        val old = host()
        exhaust(old)
        val next = host(false)
        assertEquals(true, ReflectionHelpers.callInstanceMethod<Boolean>(next, "adoptBackgroundSession"))
        assertEquals(5, field<WirelessStartupRetryBudget>(next, "startupRetryBudget").retries)
        assertTrue(field(next, "startupRetryStopped"))
    }

    @Test fun previousOwnerCallbackCannotClearAdoptedActiveSession() {
        val old = host()
        val stale = listener(old)
        val next = host(false)
        assertEquals(true, ReflectionHelpers.callInstanceMethod<Boolean>(next, "adoptBackgroundSession"))
        CarPlayBackgroundSession.active = true
        stale.onSessionEnded(mock(AirPlaySession::class.java))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("The previous owner's queued callback must not change the new owner's state", CarPlayBackgroundSession.active)
    }

    @Test fun shortConnectionsDoNotResetRecoveryBackoff() {
        val h = host()
        set(h, "reconnectAttempts", 3)
        listener(h).onSessionActive(mock(AirPlaySession::class.java))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Only a stable session should reset enhanced recovery backoff", 3, field<Int>(h, "reconnectAttempts"))
    }

    @Test fun manualDisconnectDoesNotAllowAutomaticPhoneReturnLaunch() {
        manualDisconnect(expectLaunch = false)
    }

    @Test fun profileOffKeepsOriginalBluetoothWakeAfterDisconnect() {
        JunsunRecoverySettings.save(app, false)
        manualDisconnect(expectLaunch = true)
    }

    private fun manualDisconnect(expectLaunch: Boolean) {
        host()
        val service = Robolectric.buildService(DiPlaySessionService::class.java).create().get()
        service.onStartCommand(Intent(app, DiPlaySessionService::class.java).setAction(DiPlaySessionService.ACTION_STOP), 0, 1)
        hosts.forEach { field<PausedExecutorService>(it, "teardownExecutor").runAll() }
        shadowOf(Looper.getMainLooper()).idle()
        while (shadowOf(app).nextStartedActivity != null) { }
        PhoneBluetoothReceiver().onReceive(app, acl())
        assertEquals("Only the enhanced profile latches Disconnect", expectLaunch, shadowOf(app).nextStartedActivity != null)
    }

    @Test fun controlEndedAfterSuccessfulBootstrapDoesNotScheduleRecovery() {
        val h = host()
        CarPlayBackgroundSession.active = true
        report(h, CarPlayStatus.RunningWireless)
        report(h, CarPlayStatus.ControlEnded)
        assertFalse(field(h, "reconnectScheduled"))
        assertTrue(CarPlayBackgroundSession.active)
    }

    @Test fun profileOffKeepsOriginalRetainedSlotAndBudgetAdoption() {
        JunsunRecoverySettings.save(app, false)
        val old = host()
        exhaust(old)
        PhoneBluetoothReceiver().onReceive(app, acl())
        assertFalse(field(old, "reconnectScheduled"))
        val next = host(false)
        assertTrue(ReflectionHelpers.callInstanceMethod(next, "adoptBackgroundSession"))
        assertEquals(0, field<WirelessStartupRetryBudget>(next, "startupRetryBudget").retries)
        assertFalse(field(next, "startupRetryStopped"))
    }

    @Test fun profileOffKeepsOriginalCallbackAndShortSessionBehaviour() {
        JunsunRecoverySettings.save(app, false)
        val old = host()
        set(old, "reconnectAttempts", 3)
        val stale = listener(old)
        val session = mock(AirPlaySession::class.java)
        stale.onSessionActive(session)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, field<Int>(old, "reconnectAttempts"))
        val next = host(false)
        assertTrue(ReflectionHelpers.callInstanceMethod(next, "adoptBackgroundSession"))
        CarPlayBackgroundSession.active = true
        stale.onSessionEnded(session)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(CarPlayBackgroundSession.active)
    }

    @Test fun aReturnedPhoneGetsOneProbeAndDuplicatesCannotGrantAnotherBudget() {
        val h = host()
        exhaust(h)
        val before = construction.constructed().size
        repeat(5) { PhoneBluetoothReceiver().onReceive(app, acl()) }
        shadowOf(Looper.getMainLooper()).idle()
        field<PausedExecutorService>(h, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(before + 1, construction.constructed().size)
        report(h, CarPlayStatus.Failed("test failure"))
        assertTrue(field(h, "startupRetryStopped"))
        repeat(5) { PhoneBluetoothReceiver().onReceive(app, acl()) }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
        assertEquals(before + 1, construction.constructed().size)
    }

    @Test fun adoptionTransfersOnePendingRetryWithItsOriginalDeadline() {
        val old = host()
        report(old, CarPlayStatus.Failed("test timeout", startupFailure = WirelessStartupFailure.FIRST_TCP_TIMEOUT))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        val next = host(false)
        assertTrue(ReflectionHelpers.callInstanceMethod(next, "adoptBackgroundSession"))
        assertFalse(field(old, "reconnectScheduled"))
        assertTrue(field(next, "reconnectScheduled"))
        val before = construction.constructed().size
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        field<PausedExecutorService>(next, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(before + 1, construction.constructed().size)
        assertEquals(1, field<WirelessStartupRetryBudget>(next, "startupRetryBudget").retries)
    }

    @Test fun activeSessionAndPermanentFailureIgnorePhoneReturn() {
        val h = host()
        CarPlayBackgroundSession.active = true
        repeat(3) { PhoneBluetoothReceiver().onReceive(app, acl()) }
        assertFalse(field(h, "reconnectScheduled"))
        CarPlayBackgroundSession.active = false
        report(h, CarPlayStatus.Failed("unsupported", startupFailure = WirelessStartupFailure.BLUETOOTH_UNUSABLE))
        repeat(3) { PhoneBluetoothReceiver().onReceive(app, acl()) }
        assertFalse(field(h, "reconnectScheduled"))
        assertTrue(field(h, "startupRetryStopped"))
    }

    @Test fun profileOffAlsoKeepsControlEndedInformational() {
        JunsunRecoverySettings.save(app, false)
        controlEndedAfterSuccessfulBootstrapDoesNotScheduleRecovery()
    }

    @Test fun aRecoveredActiveSessionCancelsItsPendingFullRestart() {
        val h = host()
        report(h, CarPlayStatus.Failed("test transient failure"))
        listener(h).onSessionActive(mock(AirPlaySession::class.java))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        assertEquals(1, construction.constructed().size)
        assertFalse(field(h, "reconnectScheduled"))
        assertTrue(CarPlayBackgroundSession.active)
    }

    @Test fun repeatedShortSessionsIncreaseEnhancedBackoff() = shortCycles(enhanced = true)
    @Test fun repeatedShortSessionsKeepOriginalBackoffWhenOff() = shortCycles(enhanced = false)

    private fun shortCycles(enhanced: Boolean) {
        JunsunRecoverySettings.save(app, enhanced)
        val h = host()
        repeat(3) { cycle ->
            val session = mock(AirPlaySession::class.java)
            val callbacks = listener(h)
            callbacks.onSessionActive(session)
            callbacks.onSessionEnded(session)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(if (enhanced) cycle + 1 else 1, field<Int>(h, "reconnectAttempts"))
            val delay = if (enhanced) 2L shl cycle else 2L
            val before = construction.constructed().size
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(delay * 1000 - 1))
            assertEquals(before, construction.constructed().size)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1))
            field<PausedExecutorService>(h, "teardownExecutor").runAll()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(before + 1, construction.constructed().size)
        }
    }

    @Test fun pendingRetryCannotRestartAfterManualDisconnect() {
        val h = host()
        report(h, CarPlayStatus.Failed("test failure"))
        val service = Robolectric.buildService(DiPlaySessionService::class.java).create().get()
        service.onStartCommand(Intent(app, DiPlaySessionService::class.java).setAction(DiPlaySessionService.ACTION_STOP), 0, 1)
        field<PausedExecutorService>(h, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
        assertEquals(1, construction.constructed().size)
        assertFalse(CarPlayBackgroundSession.hasSession())
        assertTrue(JunsunRecoverySettings.automaticStartBlocked(app))
        JunsunRecoverySettings.explicitConnect(app)
        assertFalse(JunsunRecoverySettings.automaticStartBlocked(app))
    }

    @Test fun disablingTheProfileAppliesAtTheNextControllerWithoutDroppingTheCurrentOne() {
        val h = host()
        val active = field<CarPlayController>(h, "controller")
        JunsunRecoverySettings.save(app, false)
        assertNotNull(CarPlayBackgroundSession.recoveryPolicy)
        verify(active, never()).close()
        report(h, CarPlayStatus.Failed("test failure"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        field<PausedExecutorService>(h, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(CarPlayBackgroundSession.recoveryPolicy)
        assertEquals(2, construction.constructed().size)
    }

    @Test fun stableFrameTimerFollowsTheSessionDuringAdoption() {
        val old = host()
        val session = mock(AirPlaySession::class.java)
        val c = field<CarPlayController>(old, "controller")
        `when`(c.activeAirPlaySession()).thenReturn(session)
        set(old, "reconnectAttempts", 3)
        listener(old).onSessionActive(session)
        listener(old).onVideoFrameRendered(session)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        val next = host(false)
        assertTrue(ReflectionHelpers.callInstanceMethod(next, "adoptBackgroundSession"))
        assertEquals(3, field<Int>(next, "reconnectAttempts"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(29))
        assertEquals(3, field<Int>(next, "reconnectAttempts"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(0, field<Int>(next, "reconnectAttempts"))
    }

    @Test fun replayOfOldRunningControlDoesNotErasePendingLossDuringAdoption() {
        val old = host()
        listener(old).onSessionEnded(mock(AirPlaySession::class.java))
        shadowOf(Looper.getMainLooper()).idle()
        val controller = field<CarPlayController>(old, "controller")
        val replaying = doAnswer { call ->
            val replay = call.getArgument<(CarPlayStatus) -> Unit>(1)
            Handler(Looper.getMainLooper()).post { replay(CarPlayStatus.RunningWireless) }
            null
        }.`when`(controller)
        CarPlayController::class.java.getDeclaredMethod("attachUi", AirPlaySessionListener::class.java, Function1::class.java)
            .invoke(replaying, any<AirPlaySessionListener>(), any<(CarPlayStatus) -> Unit>())
        val next = host(false)
        assertTrue(ReflectionHelpers.callInstanceMethod(next, "adoptBackgroundSession"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        field<PausedExecutorService>(next, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(2, construction.constructed().size)
    }

    @Test fun stateDistinguishesPendingTeardownAndNewConnection() {
        val h = host()
        assertEquals("CONNECTING", CarPlayBackgroundSession.recoveryState())
        report(h, CarPlayStatus.Failed("test transient failure"))
        assertEquals("WAITING_RECONNECT", CarPlayBackgroundSession.recoveryState())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertEquals("STOPPING", CarPlayBackgroundSession.recoveryState())
        field<PausedExecutorService>(h, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("CONNECTING", CarPlayBackgroundSession.recoveryState())
    }

    @Test fun reviewRecoveredActiveSessionSurvivesAdoptionAndOriginalRetryDeadline() {
        val old = host()
        report(old, CarPlayStatus.Failed("test transient failure"))
        val session = mock(AirPlaySession::class.java)
        listener(old).onSessionActive(session)
        `when`(field<CarPlayController>(old, "controller").activeAirPlaySession()).thenReturn(session)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        val next = host(false)
        assertTrue(ReflectionHelpers.callInstanceMethod(next, "adoptBackgroundSession"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        field<PausedExecutorService>(next, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Adoption must not re-arm a restart of a recovered session", 1, construction.constructed().size)
        assertTrue(CarPlayBackgroundSession.active)
        assertEquals("ACTIVE", CarPlayBackgroundSession.recoveryState())
    }

    private fun home(intent: Intent = Intent()): org.robolectric.android.controller.ActivityController<DiPlayActivity> {
        DiPlayPreferences.saveAutoConnect(app, false)
        DiPlayPreferences.saveDefaultConnectionMode(app, DefaultConnectionMode.WIRELESS)
        AirPlayPersistence.saveWirelessHotspotMode(app, com.shilapi.xcertplay.orchestration.WirelessHotspotMode.WIFI_P2P)
        return Robolectric.buildActivity(DiPlayActivity::class.java, intent).create().start().resume()
    }

    private fun projectionIntents(ui: DiPlayActivity): List<Intent> = buildList {
        while (true) {
            val intent = shadowOf(ui).nextStartedActivity ?: break
            if (intent.component?.className?.endsWith("CarPlayHostActivity") == true) add(intent)
        }
    }

    @Test fun reviewAutomaticSourcesShareOneReservationBeforeSessionRegistration() {
        val ui = home()
        try {
            projectionIntents(ui.get())
            DiPlayPreferences.saveAutoConnect(app, true)
            val bluetooth = Intent().putExtra(PhoneBluetoothReceiver.EXTRA_AUTO_CONNECT, PhoneBluetoothReceiver.launchToken)
                .putExtra(JunsunRecoveryDiagnostics.EXTRA_SOURCE, JunsunRecoveryDiagnostics.Source.BLUETOOTH.name)
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "onNewIntent", from(Intent::class.java, bluetooth))
            ui.pause().resume()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Queued auto requests must be coalesced before the host exists", 1, projectionIntents(ui.get()).size)
            assertTrue(JunsunRecoveryDiagnostics.report(app), JunsunRecoveryDiagnostics.report(app).contains("launch=BLUETOOTH"))
        } finally { ui.pause().stop().destroy(); DiPlayPreferences.saveAutoConnect(app, false) }
    }

    @Test fun reviewThreeIndependentWarmResumeConnectionLossCycles() {
        val ui = home()
        try {
            projectionIntents(ui.get())
            DiPlayPreferences.saveAutoConnect(app, true)
            repeat(3) { cycle ->
                ui.pause().resume()
                shadowOf(Looper.getMainLooper()).idle()
                val launches = projectionIntents(ui.get())
                assertEquals("Independent cycle ${cycle + 1} must be admitted once", 1, launches.size)
                val h = host(intent = launches.single())
                h.javaClass.getDeclaredMethod("shutdown", Boolean::class.javaPrimitiveType, String::class.java, Function0::class.java)
                    .apply { isAccessible = true }.invoke(h, false, "test transport loss", {})
                field<PausedExecutorService>(h, "teardownExecutor").runAll()
                shadowOf(Looper.getMainLooper()).idle()
                assertFalse(CarPlayBackgroundSession.hasSession())
            }
        } finally { ui.pause().stop().destroy(); DiPlayPreferences.saveAutoConnect(app, false) }
    }

    @Test fun reviewContinuationCannotClearLaterManualDisconnect() {
        val ui = home()
        try {
            JunsunRecoverySettings.userStop(ui.get())
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connect", from(Boolean::class.javaPrimitiveType, true))
            assertTrue("Only a new user Connect action can remove the stop latch", JunsunRecoverySettings.automaticStartBlocked(app))
            assertTrue(projectionIntents(ui.get()).isEmpty())
        } finally { ui.pause().stop().destroy() }
    }

    @Test @Config(shadows = [DeferredWifiShadow::class])
    fun reviewDelayedWifiResetCallbackCannotClearManualDisconnect() {
        val ui = home()
        try {
            projectionIntents(ui.get())
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "resetWirelessGroup")
            JunsunRecoverySettings.userStop(ui.get())
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(JunsunRecoverySettings.automaticStartBlocked(app))
            assertTrue(projectionIntents(ui.get()).isEmpty())
        } finally { ui.pause().stop().destroy() }
    }

    @org.robolectric.annotation.Implements(android.net.wifi.p2p.WifiP2pManager::class)
    class DeferredWifiShadow {
        @org.robolectric.annotation.Implementation
        fun initialize(context: Context, looper: Looper, listener: android.net.wifi.p2p.WifiP2pManager.ChannelListener?) =
            mock(android.net.wifi.p2p.WifiP2pManager.Channel::class.java)
        @org.robolectric.annotation.Implementation
        fun requestGroupInfo(channel: android.net.wifi.p2p.WifiP2pManager.Channel,
            listener: android.net.wifi.p2p.WifiP2pManager.GroupInfoListener) {
            Handler(Looper.getMainLooper()).post { listener.onGroupInfoAvailable(null) }
        }
    }

    @Test @Config(sdk = [33]) fun reviewPermissionResultCannotClearLaterManualDisconnect() {
        val ui = home()
        try {
            shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connect", from(Boolean::class.javaPrimitiveType, true))
            JunsunRecoverySettings.userStop(ui.get())
            val codes = field<Map<String, Int>>(ui.get().activityResultRegistry, "mKeyToRc")
            assertTrue(ui.get().activityResultRegistry.dispatchResult(codes.getValue("activity_rq#0"), true))
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(JunsunRecoverySettings.automaticStartBlocked(app))
            assertTrue(projectionIntents(ui.get()).isEmpty())
        } finally { ui.pause().stop().destroy() }
    }

    @Test fun reviewPermanentWifiFailureCancelsPendingRetryAndRejectsLateLoss() {
        val h = host()
        report(h, CarPlayStatus.Failed("test transient failure"))
        report(h, CarPlayStatus.Failed("test reset required", wifiResetRequired = true))
        listener(h).onSessionEnded(mock(AirPlaySession::class.java))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        field<PausedExecutorService>(h, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("BLOCKED", CarPlayBackgroundSession.recoveryState())
        assertEquals(1, construction.constructed().size)
    }

    @Test fun reviewBlockedPolicyCannotBeOverwrittenByLostOrQueued() {
        val policy = JunsunRecoveryPolicy()
        policy.failure(permanent = true)
        policy.lost()
        policy.queued(JunsunRecoveryPolicy.Retry("test", 10, false))
        assertEquals(JunsunRecoveryPolicy.State.BLOCKED, policy.state)
        assertNull(policy.pending)
    }

    @Test fun reviewBluetoothFirstResumeIsNotReportedAsAnActivityResumption() {
        val ui = home(Intent().putExtra(PhoneBluetoothReceiver.EXTRA_AUTO_CONNECT, PhoneBluetoothReceiver.launchToken)
            .putExtra(JunsunRecoveryDiagnostics.EXTRA_SOURCE, JunsunRecoveryDiagnostics.Source.BLUETOOTH.name))
        try {
            assertTrue(JunsunRecoveryDiagnostics.report(app).contains("resumed=false"))
        } finally { ui.pause().stop().destroy() }
    }

    @Test fun reviewDiagnosticsSeparateProcessAndSessionAttempts() {
        val before = JunsunRecoveryDiagnostics.attempt
        val first = host()
        report(first, CarPlayStatus.Failed("test failure"))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        field<PausedExecutorService>(first, "teardownExecutor").runAll()
        shadowOf(Looper.getMainLooper()).idle()
        val report = JunsunRecoveryDiagnostics.report(app)
        assertTrue(report, report.contains("processAttempts=${before + 2}"))
        assertTrue(report, report.contains("sessionAttempt=2"))
    }

    @Test fun reviewNewSessionRetainsPreviousEndButResetsSessionAttempt() {
        val first = host()
        report(first, CarPlayStatus.Failed("test transient"))
        CarPlayBackgroundSession.clear()
        host()
        val report = JunsunRecoveryDiagnostics.report(app)
        assertTrue(report, report.contains("sessionAttempt=1"))
        assertTrue(report, report.contains("previousSessionEnd=STARTUP_FAILURE"))
    }

    @Test fun reviewManualStopSurvivesActivityChangeAndOnlyUserConnectClearsIt() {
        JunsunRecoverySettings.userStop(app)
        val ui = home()
        try {
            assertTrue(JunsunRecoverySettings.automaticStartBlocked(app))
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connectFromUser", from(Boolean::class.javaPrimitiveType, true))
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(JunsunRecoverySettings.automaticStartBlocked(app))
            assertEquals(1, projectionIntents(ui.get()).size)
        } finally { ui.pause().stop().destroy() }
    }

    @Test fun reviewSettingsAndPermissionRoundTripsWithoutNewSessionDoNotRearmWarmResume() {
        val ui = home()
        try {
            DiPlayPreferences.saveAutoConnect(app, true)
            ui.pause().resume()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, projectionIntents(ui.get()).size)
            JunsunStartGate.cancel()
            repeat(3) { ui.pause().resume(); shadowOf(Looper.getMainLooper()).idle() }
            assertTrue(projectionIntents(ui.get()).isEmpty())
        } finally { ui.pause().stop().destroy(); DiPlayPreferences.saveAutoConnect(app, false) }
    }

    @Test fun reviewPendingAutomaticLaunchCannotSurviveLaterDisconnect() {
        val ui = home()
        try {
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connectAutomatically", from(Boolean::class.javaPrimitiveType, true))
            JunsunRecoverySettings.userStop(app)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(projectionIntents(ui.get()).isEmpty())
            assertEquals(0, construction.constructed().size)
        } finally { ui.pause().stop().destroy() }
    }

    @Test fun reviewOffRetainsLegacyAutomaticLaunchAdmission() {
        JunsunRecoverySettings.save(app, false)
        val ui = home()
        try {
            repeat(2) { ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connectAutomatically", from(Boolean::class.javaPrimitiveType, true)) }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(2, projectionIntents(ui.get()).size)
        } finally { ui.pause().stop().destroy() }
    }

    @Test @Config(sdk = [33]) fun reviewPermissionHandoffRetainsOriginalTransportAndOneLaunch() {
        val ui = home()
        try {
            shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connectFromUser", from(Boolean::class.javaPrimitiveType, false))
            ui.recreate()
            val codes = field<Map<String, Int>>(ui.get().activityResultRegistry, "mKeyToRc")
            ui.get().activityResultRegistry.dispatchResult(codes.getValue("activity_rq#0"), true)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, projectionIntents(ui.get()).size)
            assertFalse("Permission handoff must retain USB choice", AirPlayPersistence.loadWirelessEnabled(app))
        } finally { ui.pause().stop().destroy() }
    }

    @Test fun reviewPermanentFailureKeepsEndReasonThroughLateCleanup() {
        val h = host()
        report(h, CarPlayStatus.Failed("test reset required", wifiResetRequired = true))
        report(h, CarPlayStatus.Failed("late cleanup failure"))
        listener(h).onSessionEnded(mock(AirPlaySession::class.java))
        val text = JunsunRecoveryDiagnostics.report(app)
        assertTrue(text, text.contains("end=WIFI_RESET_REQUIRED"))
        assertTrue(text, text.contains("reconnect=CONFIGURATION"))
    }

    @Test fun reviewAclIntentResumeAndConnectOnOpenConvergeBeforeHostRegistration() {
        while (shadowOf(app).nextStartedActivity != null) { }
        DiPlayPreferences.saveAutoConnect(app, true)
        DiPlayPreferences.saveDefaultConnectionMode(app, DefaultConnectionMode.WIRELESS)
        AirPlayPersistence.saveWirelessHotspotMode(app, com.shilapi.xcertplay.orchestration.WirelessHotspotMode.WIFI_P2P)
        PhoneBluetoothReceiver().onReceive(app, acl())
        val launch = shadowOf(app).nextStartedActivity
        assertNotNull(launch)
        val ui = Robolectric.buildActivity(DiPlayActivity::class.java, launch).create().start().resume()
        try {
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "onNewIntent", from(Intent::class.java, Intent(launch)))
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connectAutomatically", from(Boolean::class.javaPrimitiveType, true))
            ui.pause().resume()
            shadowOf(Looper.getMainLooper()).idle()
            val projections = projectionIntents(ui.get())
            assertEquals(1, projections.size)
            host(intent = projections.single())
            assertEquals(1, construction.constructed().size)
        } finally { ui.pause().stop().destroy(); DiPlayPreferences.saveAutoConnect(app, false) }
    }

    @Test fun reviewCancelHotspotDialogReleasesAdmissionWithoutClearingManualStop() {
        val ui = home()
        try {
            val request = JunsunStartGate.begin(app, ui.get(), true, true)!!
            set(ui.get(), "recoveryRequest", request)
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "carHotspotOffDialog")
            org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
                .getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(JunsunStartGate.valid(app, request, ui.get()))
            assertNotNull(JunsunStartGate.begin(app, ui.get(), true, true))
        } finally { ui.pause().stop().destroy() }
    }

    @Test fun reviewExistingSettingsReconnectCanReplaceARegisteredSession() {
        val h = host()
        val ui = home()
        try {
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connect", from(Boolean::class.javaPrimitiveType, true))
            assertTrue("Existing consented settings reconnect must still stop the old session", CarPlayBackgroundSession.isStopping())
            field<PausedExecutorService>(h, "teardownExecutor").runAll()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, projectionIntents(ui.get()).size)
        } finally { ui.pause().stop().destroy() }
    }

    @Test fun reviewSetupFailureReleasesReservationWithoutResumeLoop() {
        val ui = home()
        try {
            set(ui.get(), "setupError", "test setup error")
            ReflectionHelpers.callInstanceMethod<Unit>(ui.get(), "connectAutomatically", from(Boolean::class.javaPrimitiveType, true))
            shadowOf(Looper.getMainLooper()).idle()
            assertNotNull(JunsunStartGate.begin(app, ui.get(), true, true))
            assertTrue(projectionIntents(ui.get()).isEmpty())
        } finally { ui.pause().stop().destroy() }
    }

    private fun set(h: Any, name: String, value: Any) = ReflectionHelpers.setField(h, name, value)
    private fun <T> field(h: Any, name: String): T = ReflectionHelpers.getField(h, name)
}
