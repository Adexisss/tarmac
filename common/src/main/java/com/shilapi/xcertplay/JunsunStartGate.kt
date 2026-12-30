package com.shilapi.xcertplay

import android.content.Context
import java.lang.ref.WeakReference
import java.util.UUID

/** Admission only. The Activity handler and host reconnect Runnable remain the only executors. */
internal object JunsunStartGate {
    const val EXTRA_REQUEST = "tarmac.recovery.request"
    enum class Stage { RESERVED, QUEUED, EXECUTING, WAITING, LAUNCHING }
    class Ticket internal constructor(val id: String, val epoch: Long, val wireless: Boolean, owner: Any?) {
        internal var owner = WeakReference(owner)
        internal var stage = Stage.RESERVED
    }
    private var current: Ticket? = null
    @Synchronized fun begin(context: Context, owner: Any?, wireless: Boolean, automatic: Boolean): Ticket? {
        if (JunsunRecoverySettings.automaticStartBlocked(context)) return null
        if (automatic && (CarPlayBackgroundSession.hasSession() || current != null)) return null
        return Ticket(UUID.randomUUID().toString(), JunsunRecoverySettings.stopEpoch(context), wireless, owner)
            .also { current = it }
    }
    @Synchronized fun claim(context: Context, id: String?, owner: Any): Ticket? = current?.takeIf {
        it.id == id && valid(context, it)
    }?.also {
        if (it.owner.get() !== owner && it.stage == Stage.QUEUED) it.stage = Stage.RESERVED
        it.owner = WeakReference(owner)
    }
    @Synchronized fun valid(context: Context, ticket: Ticket?, owner: Any? = null): Boolean =
        ticket != null && current === ticket && ticket.epoch == JunsunRecoverySettings.stopEpoch(context) &&
            !JunsunRecoverySettings.automaticStartBlocked(context) && (owner == null || ticket.owner.get() === owner)
    @Synchronized fun move(context: Context, ticket: Ticket?, owner: Any, from: Stage, to: Stage): Boolean {
        if (!valid(context, ticket, owner) || ticket!!.stage != from) return false
        ticket.stage = to
        return true
    }
    @Synchronized fun cancel(ticket: Ticket? = current) { if (current === ticket) current = null }
    @Synchronized fun registered(id: String?) { if (id != null && current?.id == id) current = null }
    @Synchronized fun accepts(context: Context, id: String?): Boolean =
        !JunsunRecoverySettings.automaticStartBlocked(context) &&
            (id == null || current?.let { it.id == id && valid(context, it) && it.stage == Stage.LAUNCHING } == true)
}
