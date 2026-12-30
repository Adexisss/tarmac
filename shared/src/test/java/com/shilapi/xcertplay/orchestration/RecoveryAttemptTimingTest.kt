package com.shilapi.xcertplay.orchestration

import com.shilapi.xcertplay.airplay.*
import com.shilapi.xcertplay.transport.Iap2IdentificationConfig
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class RecoveryAttemptTimingTest {
    @Test fun nextWirelessAttemptDoesNotReusePreviousFrameOrRadioWaits() {
        var now = 0L
        val timing = RecoveryTiming { now }
        val controller = CarPlayController(RuntimeEnvironment.getApplication(),
            CarPlayRuntimeConfig(mfiTarget = MfiTarget.LOCAL, transport = CarPlayTransport.WIRELESS,
                identification = Iap2IdentificationConfig(name = "test", modelIdentifier = "test", manufacturer = "test",
                    serialNumber = "test", firmwareVersion = "1", hardwareVersion = "1", carPlayUsbInterfaceNumber = 3)),
            AirPlayConfig("test", "test", "", "1", AirPlayDisplayConfig(800, 480)),
            AirPlayIdentity.generate(), PairingStore(), object : AirPlaySessionListener {},
            object : AirPlayMediaHandler {}, {}, recoveryTiming = timing)
        try {
            timing.bluetoothWait { now += 20 }
            timing.wifiWait { now += 40 }
            timing.rendered()
            val phase = controller.javaClass.getDeclaredField("phase").apply { isAccessible = true }
            phase.set(controller, phase.type.enumConstants!!.single { it.toString() == "WIRELESS" })
            controller.javaClass.getDeclaredMethod("runWireless", Int::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(controller, 0)
            // No MFi client: exits before radio I/O. Only the diagnostic reset is under test.
            assertEquals("bluetoothWaitMs=unknown wifiWaitMs=unknown firstFrameMs=unknown", timing.report())
        } finally { controller.close(); assertTrue(controller.awaitClosed(2_000)) }
    }
}
