package com.shilapi.xcertplay

import android.content.Context
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class JunsunStartGateTest {
    private val app get() = RuntimeEnvironment.getApplication()
    @Before fun setup() {
        CarPlayBackgroundSession.clear()
        JunsunStartGate.cancel()
        app.getSharedPreferences("junsun_recovery", Context.MODE_PRIVATE).edit().clear().putBoolean("enabled", true).commit()
    }
    @After fun cleanup() { JunsunStartGate.cancel(); CarPlayBackgroundSession.clear() }

    @Test fun allAutomaticSourcesShareReservationThroughPermissionAndLaunch() {
        val owner = Any()
        val ticket = JunsunStartGate.begin(app, owner, true, true)!!
        assertNull(JunsunStartGate.begin(app, Any(), true, true))
        assertTrue(JunsunStartGate.move(app, ticket, owner, JunsunStartGate.Stage.RESERVED, JunsunStartGate.Stage.QUEUED))
        assertTrue(JunsunStartGate.move(app, ticket, owner, JunsunStartGate.Stage.QUEUED, JunsunStartGate.Stage.EXECUTING))
        ticket.stage = JunsunStartGate.Stage.WAITING
        assertNull(JunsunStartGate.begin(app, owner, true, true))
        assertTrue(JunsunStartGate.move(app, ticket, owner, JunsunStartGate.Stage.WAITING, JunsunStartGate.Stage.EXECUTING))
        assertFalse(JunsunStartGate.move(app, ticket, owner, JunsunStartGate.Stage.WAITING, JunsunStartGate.Stage.EXECUTING))
        ticket.stage = JunsunStartGate.Stage.LAUNCHING
        assertTrue(JunsunStartGate.accepts(app, ticket.id))
        assertNull(JunsunStartGate.begin(app, owner, true, true))
        JunsunStartGate.registered(ticket.id)
        assertFalse(JunsunStartGate.accepts(app, ticket.id))
    }
    @Test fun activityHandoffRejectsOldOwnerAndRequeuesOnlyOnce() {
        val old = Any(); val next = Any()
        val ticket = JunsunStartGate.begin(app, old, true, true)!!
        ticket.stage = JunsunStartGate.Stage.QUEUED
        assertSame(ticket, JunsunStartGate.claim(app, ticket.id, next))
        assertEquals(JunsunStartGate.Stage.RESERVED, ticket.stage)
        assertFalse(JunsunStartGate.valid(app, ticket, old))
        assertTrue(JunsunStartGate.valid(app, ticket, next))
    }
    @Test fun manualStopInvalidatesPermissionWifiAndAlreadyLaunchedContinuations() {
        val owner = Any()
        val ticket = JunsunStartGate.begin(app, owner, true, true)!!
        ticket.stage = JunsunStartGate.Stage.LAUNCHING
        JunsunRecoverySettings.userStop(app)
        assertFalse(JunsunStartGate.valid(app, ticket, owner))
        assertFalse(JunsunStartGate.accepts(app, ticket.id))
        assertNull(JunsunStartGate.begin(app, owner, true, true))
        JunsunRecoverySettings.explicitConnect(app)
        val newer = JunsunStartGate.begin(app, owner, true, false)!!
        assertTrue(JunsunStartGate.valid(app, newer, owner))
        assertFalse(JunsunStartGate.valid(app, ticket, owner))
    }
    @Test fun processLocalReservationLossCannotRestoreOldIntentOrPersistentManualStop() {
        val old = JunsunStartGate.begin(app, Any(), true, true)!!
        JunsunRecoverySettings.userStop(app)
        JunsunStartGate.cancel() // process-local loss, preferences survive
        assertNull(JunsunStartGate.claim(app, old.id, Any()))
        assertFalse(JunsunStartGate.accepts(app, old.id))
        assertTrue(JunsunRecoverySettings.automaticStartBlocked(app))
    }
    @Test fun cancellationAndLaunchFailurePermitNewRequestButRejectOldCallback() {
        val owner = Any()
        val old = JunsunStartGate.begin(app, owner, true, true)!!
        JunsunStartGate.cancel(old)
        val next = JunsunStartGate.begin(app, owner, true, true)!!
        assertFalse(JunsunStartGate.valid(app, old, owner))
        JunsunStartGate.cancel(old)
        assertTrue(JunsunStartGate.valid(app, next, owner))
    }
}
