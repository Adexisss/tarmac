package com.shilapi.xcertplay

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 33])
class PhoneBluetoothReceiverTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val selected = "12:34:56:78:9A:BC"

    @Before fun reset() {
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        JunsunStartGate.cancel()
        app.getSharedPreferences("junsun_recovery", Context.MODE_PRIVATE).edit().clear().commit()
        DiPlayPreferences.saveConnectOnPhoneBluetooth(app, false)
        app.getSharedPreferences("diplay_phone_wake", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("diplay_phone_wake_diagnostics", Context.MODE_PRIVATE).edit().clear().commit()
        CarPlayBackgroundSession.clear()
        // Saved in lowercase on purpose: the receiver must match the (always uppercase) device
        // address case-insensitively; Robolectric refuses to build a lowercase remote device.
        DiPlayPreferences.savePhone(app, selected.lowercase(), "iPhone")
    }

    @After fun cleanup() { JunsunStartGate.cancel(); CarPlayBackgroundSession.clear() }

    private fun event(address: String): Intent {
        val device = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(address)
        return Intent(BluetoothDevice.ACTION_ACL_CONNECTED)
            .putExtra(BluetoothDevice.EXTRA_DEVICE, device)
    }

    @Test fun onlySelectedPhoneWithOptInLaunchesOnce() {
        val launches = mutableListOf<Intent>()
        val context = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) { launches += intent }
        }
        val receiver = PhoneBluetoothReceiver()
        receiver.onReceive(context, event(selected))
        assertTrue(launches.isEmpty())
        DiPlayPreferences.saveConnectOnPhoneBluetooth(app, true)
        receiver.onReceive(context, event("AA:BB:CC:DD:EE:FF"))
        assertTrue(launches.isEmpty())
        receiver.onReceive(context, event(selected))
        receiver.onReceive(context, event(selected))
        assertEquals(1, launches.size)
        assertEquals(DiPlayActivity::class.java.name, launches.single().component?.className)
        assertEquals(PhoneBluetoothReceiver.launchToken, launches.single().getStringExtra(PhoneBluetoothReceiver.EXTRA_AUTO_CONNECT))
        assertTrue(PhoneWakeDiagnostics.report(app).contains("result=startActivity-returned"))
    }

    @Test fun rejectedReservationDoesNotThrottleNextAdmittedBluetoothEvent() {
        app.getSharedPreferences("junsun_recovery", Context.MODE_PRIVATE).edit().putBoolean("enabled", true).commit()
        DiPlayPreferences.saveConnectOnPhoneBluetooth(app, true)
        val launches = mutableListOf<Intent>()
        val context = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) { launches += intent }
        }
        val pending = JunsunStartGate.begin(app, Any(), true, automatic = true)!!
        val receiver = PhoneBluetoothReceiver()
        receiver.onReceive(context, event(selected))
        assertTrue(launches.isEmpty())
        JunsunStartGate.cancel(pending)
        receiver.onReceive(context, event(selected))
        assertEquals(1, launches.size)
    }

    @Test fun failedLaunchAllowsImmediateRetryAndSuccessfulLaunchStillDebounces() {
        app.getSharedPreferences("junsun_recovery", Context.MODE_PRIVATE).edit().putBoolean("enabled", true).commit()
        DiPlayPreferences.saveConnectOnPhoneBluetooth(app, true)
        var attempts = 0
        val context = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                attempts++
                if (attempts == 1) throw IllegalStateException("test launch rejection")
            }
        }
        val receiver = PhoneBluetoothReceiver()
        receiver.onReceive(context, event(selected))
        assertTrue(PhoneWakeDiagnostics.report(app).contains("result=failed"))
        receiver.onReceive(context, event(selected))
        receiver.onReceive(context, event(selected))
        assertEquals(2, attempts)
        assertTrue(PhoneWakeDiagnostics.report(app).contains("result=startActivity-returned"))
    }

    @Test @Config(sdk = [33]) fun permissionDenialDoesNotConsumeLaunchWindow() {
        DiPlayPreferences.saveConnectOnPhoneBluetooth(app, true)
        var launches = 0
        val context = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) { launches++ }
        }
        val connected = event(selected)
        shadowOf(app).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        PhoneBluetoothReceiver().onReceive(context, connected)
        assertEquals(0, launches)
        shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        PhoneBluetoothReceiver().onReceive(context, connected)
        assertEquals(1, launches)
    }
}
