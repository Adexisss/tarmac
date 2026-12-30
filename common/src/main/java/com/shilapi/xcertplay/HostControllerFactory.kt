package com.shilapi.xcertplay

import android.content.Context
import com.shilapi.xcertplay.airplay.*
import com.shilapi.xcertplay.orchestration.CarPlayController
import com.shilapi.xcertplay.orchestration.CarPlayRuntimeConfig

/** Application-scoped dependency boundary; the ordinary app uses the supplied production factory. */
interface HostControllerFactoryOwner {
    val hostControllerFactory: HostControllerFactory
}

fun interface HostControllerFactory {
    fun create(input: HostControllerInput): CarPlayController
}

data class HostControllerInput(
    val context: Context,
    val config: CarPlayRuntimeConfig,
    val display: AirPlayConfig,
    val identity: AirPlayIdentity,
    val pairings: PairingStore,
    val listener: AirPlaySessionListener,
    val media: AirPlayMediaHandler,
    val report: (com.shilapi.xcertplay.orchestration.CarPlayStatus) -> Unit,
)

internal fun createHostController(input: HostControllerInput, production: () -> CarPlayController): CarPlayController =
    (input.context.applicationContext as? HostControllerFactoryOwner)?.hostControllerFactory?.create(input) ?: production()
