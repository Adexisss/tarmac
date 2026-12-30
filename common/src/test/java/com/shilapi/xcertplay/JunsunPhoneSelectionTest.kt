package com.shilapi.xcertplay

import android.Manifest
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.os.Looper
import com.shilapi.xcertplay.orchestration.MfiTarget
import com.shilapi.xcertplay.orchestration.WirelessHotspotMode
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowBluetoothAdapter
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/** Exercise admission through the real phone-selection UI, without starting a transport. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "en")
@LooperMode(LooperMode.Mode.PAUSED)
class JunsunPhoneSelectionTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private var screen: ActivityController<DiPlayActivity>? = null
    private val phone = "11:22:33:44:55:66"

    @Before fun setup() {
        CarPlayBackgroundSession.clear()
        JunsunStartGate.cancel()
        app.getSharedPreferences("diplay", 0).edit().clear().commit()
        app.getSharedPreferences("xcertplay_airplay", 0).edit().clear().commit()
        app.getSharedPreferences("junsun_recovery", 0).edit().clear().putBoolean("enabled", true).commit()
        AirPlayPersistence.saveMfiTarget(app, MfiTarget.USB_CH341)
        AirPlayPersistence.saveWirelessHotspotMode(app, WirelessHotspotMode.WIFI_P2P)
        ShadowBluetoothAdapter.setIsBluetoothSupported(true)
        shadowOf(BluetoothAdapter.getDefaultAdapter()).apply {
            setEnabled(true)
            setBondedDevices(emptySet())
        }
    }

    @After fun cleanup() {
        ShadowAlertDialog.getLatestAlertDialog()?.dismiss()
        screen?.pause()?.stop()?.destroy()
        JunsunStartGate.cancel()
        CarPlayBackgroundSession.clear()
        ShadowBluetoothAdapter.setIsBluetoothSupported(true)
        AppAppearanceRuntime.resetForTest()
        listOf("diplay", "xcertplay_airplay", "junsun_recovery").forEach {
            app.getSharedPreferences(it, 0).edit().clear().commit()
        }
    }

    private fun open(): DiPlayActivity {
        val controller = Robolectric.buildActivity(DiPlayActivity::class.java).create().start().resume()
        screen = controller
        ReflectionHelpers.setField(controller.get(), "setupError", null)
        return controller.get()
    }

    private fun connectAutomatically(ui: DiPlayActivity) {
        ReflectionHelpers.callInstanceMethod<Unit>(ui, "connectAutomatically", from(Boolean::class.javaPrimitiveType, true))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pairPhone() {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        val device = adapter.getRemoteDevice(phone)
        shadowOf(device).setName("Test iPhone")
        shadowOf(adapter).setBondedDevices(setOf(device))
    }

    private fun assertNextAutomaticStartWorks(ui: DiPlayActivity) {
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(ReflectionHelpers.getField<Boolean>(ui, "pendingWireless"))
        assertFalse(JunsunRecoverySettings.automaticStartBlocked(app))
        // A later automatic source must be able to reserve and open the chooser again.
        pairPhone()
        connectAutomatically(ui)
        val request = ReflectionHelpers.getField<JunsunStartGate.Ticket?>(ui, "recoveryRequest")
        assertNotNull("The next automatic request was blocked by the old reservation", request)
        assertTrue(JunsunStartGate.valid(app, request, ui))
        assertEquals(JunsunStartGate.Stage.WAITING, request!!.stage)
    }

    @Test fun missingAdapterReleasesAutomaticStart() {
        val ui = open()
        ShadowBluetoothAdapter.setIsBluetoothSupported(false)
        connectAutomatically(ui)
        ShadowBluetoothAdapter.setIsBluetoothSupported(true)
        assertNextAutomaticStartWorks(ui)
    }

    @Test fun disabledBluetoothReleasesAutomaticStart() {
        val ui = open()
        shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(false)
        connectAutomatically(ui)
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(true)
        assertNextAutomaticStartWorks(ui)
    }

    @Test fun noPairedDevicesReleasesAutomaticStart() {
        val ui = open()
        connectAutomatically(ui)
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        assertNextAutomaticStartWorks(ui)
    }

    @Test fun cancelPhoneChoiceReleasesAutomaticStart() {
        pairPhone()
        val ui = open()
        connectAutomatically(ui)
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        assertNextAutomaticStartWorks(ui)
    }

    @Test fun backFromPhoneChoiceReleasesAutomaticStart() {
        pairPhone()
        val ui = open()
        connectAutomatically(ui)
        ShadowAlertDialog.getLatestAlertDialog().cancel()
        assertNextAutomaticStartWorks(ui)
    }

    @Test fun pairingAnotherPhoneReleasesAutomaticStart() {
        pairPhone()
        val ui = open()
        connectAutomatically(ui)
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
        assertNextAutomaticStartWorks(ui)
    }

    @Test @Config(sdk = [31]) fun deniedBluetoothPermissionReleasesAutomaticStart() {
        val ui = open()
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        connectAutomatically(ui)
        dispatchBluetoothResult(ui, false)
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertNextAutomaticStartWorks(ui)
    }

    @Test @Config(sdk = [31]) fun latePermissionResultCannotUndoManualStop() {
        val ui = open()
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        connectAutomatically(ui)
        JunsunRecoverySettings.userStop(app)
        dispatchBluetoothResult(ui, false)
        assertTrue(JunsunRecoverySettings.automaticStartBlocked(app))
        assertNull(JunsunStartGate.begin(app, ui, true, true))
    }

    @Test @Config(sdk = [31]) fun grantedBluetoothPermissionKeepsOriginalRequest() {
        val ui = open()
        pairPhone()
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        connectAutomatically(ui)
        val request = ReflectionHelpers.getField<JunsunStartGate.Ticket>(ui, "recoveryRequest")
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        dispatchBluetoothResult(ui, true)
        assertTrue(JunsunStartGate.valid(app, request, ui))
        assertEquals(JunsunStartGate.Stage.WAITING, request.stage)
        assertEquals(1, ShadowAlertDialog.getLatestAlertDialog().listView.adapter.count)
    }

    @Test fun cancellingOldDialogPreservesNewerRequest() {
        pairPhone()
        val ui = open()
        connectAutomatically(ui)
        val oldDialog = ShadowAlertDialog.getLatestAlertDialog()
        val next = JunsunStartGate.begin(app, ui, true, false)!!
        next.stage = JunsunStartGate.Stage.WAITING
        ReflectionHelpers.setField(ui, "recoveryRequest", next)
        oldDialog.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(JunsunStartGate.valid(app, next, ui))
        assertTrue(ReflectionHelpers.getField<Boolean>(ui, "pendingWireless"))
    }

    @Test fun cancellingOldDialogPreservesRequestClaimedByAnotherActivity() {
        pairPhone()
        val ui = open()
        connectAutomatically(ui)
        val request = ReflectionHelpers.getField<JunsunStartGate.Ticket>(ui, "recoveryRequest")
        val nextOwner = Any()
        assertSame(request, JunsunStartGate.claim(app, request.id, nextOwner))
        ShadowAlertDialog.getLatestAlertDialog().cancel()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(JunsunStartGate.valid(app, request, nextOwner))
    }

    @Test fun selectingPhoneStillLaunchesOnce() {
        pairPhone()
        val ui = open()
        connectAutomatically(ui)
        ShadowAlertDialog.getLatestAlertDialog().listView.performItemClick(null, 0, 0L)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(phone, DiPlayPreferences.phoneAddress(app))
        var launches = 0
        while (true) {
            val intent = shadowOf(ui).nextStartedActivity ?: break
            if (intent.component?.className?.endsWith("CarPlayHostActivity") == true) launches++
        }
        assertEquals(1, launches)
    }

    @Test fun stalePhoneChoiceCannotChangeSelectionAfterManualStop() {
        pairPhone()
        val ui = open()
        connectAutomatically(ui)
        val chooser = ShadowAlertDialog.getLatestAlertDialog()
        JunsunRecoverySettings.userStop(app)
        chooser.listView.performItemClick(null, 0, 0L)
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(DiPlayPreferences.phoneAddress(app))
        assertTrue(JunsunRecoverySettings.automaticStartBlocked(app))
    }

    private fun dispatchBluetoothResult(ui: DiPlayActivity, granted: Boolean) {
        val codes = ReflectionHelpers.getField<Map<String, Int>>(ui.activityResultRegistry, "mKeyToRc")
        assertTrue(ui.activityResultRegistry.dispatchResult(codes.getValue("activity_rq#1"), granted))
        shadowOf(Looper.getMainLooper()).idle()
    }
}
