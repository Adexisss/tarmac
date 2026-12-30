package com.shilapi.xcertplay.orchestration

import org.junit.Assert.*
import org.junit.Test

class RecoveryTimingTest {
    @Test fun sumsBluetoothWaitAndMeasuresWifiAndFirstFrameWithFakeMonotonicTime() {
        var now = 100L
        val timing = RecoveryTiming { now }
        timing.bluetoothWait { now += 20 }
        timing.wifiWait { now += 75 }
        timing.bluetoothWait { now += 30 }
        timing.rendered()
        now += 1000
        timing.rendered()
        assertEquals("bluetoothWaitMs=50 wifiWaitMs=75 firstFrameMs=125", timing.report())
    }
    @Test fun failedWaitIsTimedAndMissingMilestonesStayUnknown() {
        var now = 0L
        val timing = RecoveryTiming { now }
        try { timing.wifiWait { now = 12L; throw IllegalStateException("test") } } catch (_: IllegalStateException) { }
        assertEquals("bluetoothWaitMs=unknown wifiWaitMs=12 firstFrameMs=unknown", timing.report())
    }
}
