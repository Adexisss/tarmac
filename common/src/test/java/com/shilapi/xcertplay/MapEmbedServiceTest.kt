package com.shilapi.xcertplay

import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Parcel
import android.os.RemoteException
import android.view.Display
import android.view.SurfaceControlViewHost
import android.view.View
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBinder
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode

/** Isolate service consent/lifecycle handling from native SurfaceControl rendering. */
@Implements(SurfaceControlViewHost::class)
class MapEmbedSurfaceControlHostShadow {
    enum class Failure { CONSTRUCTOR, SET_VIEW, SURFACE_PACKAGE, RELAYOUT, RELEASE }

    @Implementation fun __constructor__(context: Context, display: Display, hostToken: IBinder) {
        constructions++
        failAt(Failure.CONSTRUCTOR)
    }
    @Implementation fun setView(view: View, width: Int, height: Int) {
        lastView = view
        sizes += width to height
        failAt(Failure.SET_VIEW)
    }
    @Implementation fun relayout(width: Int, height: Int) {
        resizes += width to height
        failAt(Failure.RELAYOUT)
    }
    @Implementation fun getSurfacePackage(): SurfaceControlViewHost.SurfacePackage? {
        failAt(Failure.SURFACE_PACKAGE)
        return null
    }
    @Implementation fun release() {
        releases++
        failAt(Failure.RELEASE)
    }
    private fun failAt(point: Failure) {
        if (failure == point) throw IllegalStateException("test view-host failure: $point")
    }

    companion object {
        var lastView: View? = null
        var releases = 0
        var constructions = 0
        var failure: Failure? = null
        val sizes = mutableListOf<Pair<Int, Int>>()
        val resizes = mutableListOf<Pair<Int, Int>>()

        fun reset() {
            lastView = null
            releases = 0
            constructions = 0
            failure = null
            sizes.clear()
            resizes.clear()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], shadows = [MapEmbedSurfaceControlHostShadow::class])
@LooperMode(LooperMode.Mode.PAUSED)
class MapEmbedServiceTest {
    @Before fun setup() { MapEmbedSurfaceControlHostShadow.reset() }

    @Test fun disablingSharingReleasesAlreadyAttachedMaps() {
        MapEmbedSurfaceControlHostShadow.releases = 0
        MapMirrors.streamAspect = MapMirrors.PHYSICAL_STREAM_ASPECT
        val controller = Robolectric.buildService(MapEmbedService::class.java).create()
        val service = controller.get()
        try {
            AirPlayPersistence.saveLauncherMapSharing(service, true)
            val replies = mutableListOf<Message>()
            val client = Messenger(Handler(Looper.getMainLooper()) { replies += Message.obtain(it); true })
            val endpoint = Messenger(service.onBind(Intent(MapEmbedService.ACTION)))
            endpoint.send(Message.obtain(null, MapEmbedService.MSG_ATTACH).apply {
                replyTo = client
                data = Bundle().apply {
                    putBinder(MapEmbedService.KEY_HOST_TOKEN, Binder())
                    putInt(MapEmbedService.KEY_DISPLAY_ID, Display.DEFAULT_DISPLAY)
                    putInt(MapEmbedService.KEY_WIDTH, 1200)
                    putInt(MapEmbedService.KEY_HEIGHT, 450)
                }
            })
            shadowOf(Looper.getMainLooper()).idle()
            val embeds = service.javaClass.getDeclaredField("embeds").apply { isAccessible = true }
                .get(service) as Map<*, *>
            assertEquals("Control: a launcher map was attached", 1, embeds.size)
            val root = MapEmbedSurfaceControlHostShadow.lastView as android.widget.FrameLayout
            val video = root.getChildAt(0) as android.view.TextureView
            video.surfaceTextureListener!!.onSurfaceTextureAvailable(android.graphics.SurfaceTexture(0), 1200, 450)
            assertTrue(MapMirrors.launcherShowsMap)
            video.layout(0, 0, 1200, 450)
            MapMirrors.streamAspect = MapMirrors.VIRTUAL_STREAM_ASPECT
            shadowOf(Looper.getMainLooper()).idle()
            val matrix = FloatArray(9)
            video.getTransform(android.graphics.Matrix()).getValues(matrix)
            assertEquals("An existing launcher surface must follow negotiated geometry", 1.5f,
                matrix[android.graphics.Matrix.MSCALE_Y], 0.001f)
            AirPlayPersistence.saveLauncherMapSharing(service, false)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("Turning sharing off must release existing launcher maps", embeds.isEmpty())
            assertFalse(MapMirrors.launcherShowsMap)
            assertEquals(1, MapEmbedSurfaceControlHostShadow.releases)
            assertEquals(MapEmbedService.ERROR_DISABLED,
                replies.last { it.what == MapEmbedService.MSG_ERROR }.data.getString(MapEmbedService.KEY_ERROR))
            // A delayed surface callback from the revoked view cannot re-register a mirror.
            video.surfaceTextureListener!!.onSurfaceTextureAvailable(android.graphics.SurfaceTexture(0), 1200, 450)
            assertFalse(MapMirrors.launcherShowsMap)
            // Fresh requests stay refused while consent is off.
            endpoint.send(Message.obtain(null, MapEmbedService.MSG_ATTACH).apply { replyTo = client })
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(embeds.isEmpty())
            assertEquals(MapEmbedService.ERROR_DISABLED, replies.last().data.getString(MapEmbedService.KEY_ERROR))
            // Re-enabling does not silently reconnect the old view.
            AirPlayPersistence.saveLauncherMapSharing(service, true)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(embeds.isEmpty())
        } finally {
            controller.destroy()
            MapMirrors.streamAspect = MapMirrors.PHYSICAL_STREAM_ASPECT
        }
    }
    private class Launcher(val service: MapEmbedService) {
        val replies = mutableListOf<Message>()
        val endpoint = Messenger(service.onBind(Intent(MapEmbedService.ACTION)))
        val embeds = service.javaClass.getDeclaredField("embeds").apply { isAccessible = true }
            .get(service) as Map<*, *>

        fun client() = Messenger(Handler(Looper.getMainLooper()) { replies += Message.obtain(it); true })

        fun attach(
            client: Messenger = client(),
            width: Int = 1200,
            height: Int = 450,
            displayId: Int = Display.DEFAULT_DISPLAY,
            hostToken: IBinder? = Binder(),
        ) {
            endpoint.send(Message.obtain(null, MapEmbedService.MSG_ATTACH).apply {
                replyTo = client
                data = Bundle().apply {
                    putBinder(MapEmbedService.KEY_HOST_TOKEN, hostToken)
                    putInt(MapEmbedService.KEY_DISPLAY_ID, displayId)
                    putInt(MapEmbedService.KEY_WIDTH, width)
                    putInt(MapEmbedService.KEY_HEIGHT, height)
                }
            })
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun resize(client: Messenger, width: Int, height: Int) {
            endpoint.send(Message.obtain(null, MapEmbedService.MSG_RESIZE).apply {
                replyTo = client
                data = Bundle().apply {
                    putInt(MapEmbedService.KEY_WIDTH, width)
                    putInt(MapEmbedService.KEY_HEIGHT, height)
                }
            })
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun detach(client: Messenger) {
            endpoint.send(Message.obtain(null, MapEmbedService.MSG_DETACH).apply { replyTo = client })
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun assertBadRequest() {
            assertEquals(MapEmbedService.MSG_ERROR, replies.last().what)
            assertEquals(MapEmbedService.ERROR_BAD_REQUEST, replies.last().data.getString(MapEmbedService.KEY_ERROR))
        }

        fun trackedClient(): TrackedClient = TrackedClient(client())
    }

    /** Keep Messenger delivery real while observing death registrations on its Binder proxy. */
    private class TrackedClient(destination: Messenger) {
        val binder = TrackingBinder(destination.binder)
        val messenger = Messenger(binder)
        init { assertSame(binder, messenger.binder) }
    }

    private class TrackingBinder(private val destination: IBinder) : Binder() {
        val recipients = linkedSetOf<IBinder.DeathRecipient>()
        var links = 0
        var unlinks = 0
        var failLink = false
        var failSend = false

        override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) {
            links++
            if (failLink) throw RemoteException("test dead client")
            recipients += recipient
        }

        override fun unlinkToDeath(recipient: IBinder.DeathRecipient, flags: Int): Boolean {
            unlinks++
            return recipients.remove(recipient)
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (failSend) throw RemoteException("test reply failure")
            return destination.transact(code, data, reply, flags)
        }
    }

    private fun withService(test: (Launcher) -> Unit) {
        val controller = Robolectric.buildService(MapEmbedService::class.java).create()
        try {
            AirPlayPersistence.saveLauncherMapSharing(controller.get(), true)
            test(Launcher(controller.get()))
        } finally {
            controller.destroy()
            ShadowBinder.reset()
        }
    }

    @Test fun oneAppCannotHoldManyMaps() = withService { launcher ->
        repeat(40) { launcher.attach() }
        assertEquals("One app holds ${launcher.embeds.size} decoders", 4, launcher.embeds.size)
        assertEquals(MapEmbedService.MSG_ERROR, launcher.replies.last().what)
    }

    @Test fun manyAppsCannotHoldManyMapsTogether() = withService { launcher ->
        repeat(40) { index ->
            ShadowBinder.setCallingUid(10_000 + index)
            launcher.attach()
        }
        assertEquals("All apps hold ${launcher.embeds.size} decoders", 8, launcher.embeds.size)
    }

    @Test fun aLauncherStillGetsItsMapAndCanReplaceOrFreeIt() = withService { launcher ->
        val client = Messenger(Handler(Looper.getMainLooper()) { launcher.replies += Message.obtain(it); true })
        launcher.attach(client)
        launcher.attach(client)
        assertEquals(1, launcher.embeds.size)
        assertEquals(MapEmbedService.MSG_ATTACHED, launcher.replies.last().what)
        launcher.attach()
        assertEquals(2, launcher.embeds.size)
        launcher.endpoint.send(Message.obtain(null, MapEmbedService.MSG_DETACH).apply { replyTo = client })
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, launcher.embeds.size)
    }

    @Test fun invalidSizesAreRefusedBeforeAllocatingAHost() = withService { launcher ->
        val sizes = listOf(
            0 to 450, 1200 to 0, -1 to 450, 1200 to -1,
            Int.MAX_VALUE to Int.MAX_VALUE,
            (MapEmbedService.MAX_EMBED_DIMENSION + 1) to 1,
            1 to (MapEmbedService.MAX_EMBED_DIMENSION + 1),
            4096 to 4096,
        )
        sizes.forEach { (width, height) ->
            launcher.attach(width = width, height = height)
            launcher.assertBadRequest()
            assertTrue(launcher.embeds.isEmpty())
        }
        assertEquals(0, MapEmbedSurfaceControlHostShadow.constructions)
    }

    @Test fun landscapePortraitAnd4kWindowsFitTheLimits() = withService { launcher ->
        val client = launcher.client()
        listOf(4096 to 2048, 2048 to 4096, 3840 to 2160).forEach { (width, height) ->
            launcher.attach(client, width, height)
            assertEquals(MapEmbedService.MSG_ATTACHED, launcher.replies.last().what)
            assertEquals(width to height, MapEmbedSurfaceControlHostShadow.sizes.last())
            assertEquals(1, launcher.embeds.size)
        }
    }

    @Test fun invalidReplacementPreservesTheExistingMap() = withService { launcher ->
        val client = launcher.trackedClient()
        launcher.attach(client.messenger)
        val original = launcher.embeds[client.binder]
        launcher.attach(client.messenger, width = 0)
        launcher.assertBadRequest()
        launcher.attach(client.messenger, displayId = Int.MAX_VALUE)
        launcher.assertBadRequest()
        launcher.attach(client.messenger, hostToken = null)
        launcher.assertBadRequest()
        assertSame(original, launcher.embeds[client.binder])
        assertEquals(1, MapEmbedSurfaceControlHostShadow.constructions)
        assertEquals(0, MapEmbedSurfaceControlHostShadow.releases)
        assertEquals(1, client.binder.recipients.size)
    }

    @Test fun missingDisplayIdIsRefused() = withService { launcher ->
        launcher.endpoint.send(Message.obtain(null, MapEmbedService.MSG_ATTACH).apply {
            replyTo = launcher.client()
            data = Bundle().apply {
                putBinder(MapEmbedService.KEY_HOST_TOKEN, Binder())
                putInt(MapEmbedService.KEY_WIDTH, 1200)
                putInt(MapEmbedService.KEY_HEIGHT, 450)
            }
        })
        shadowOf(Looper.getMainLooper()).idle()
        launcher.assertBadRequest()
        assertEquals(0, MapEmbedSurfaceControlHostShadow.constructions)
    }

    @Test fun invalidResizeKeepsTheCurrentMapAndAValidResizeStillWorks() = withService { launcher ->
        val client = launcher.client()
        launcher.attach(client)
        val original = launcher.embeds[client.binder]
        listOf(0 to 450, 1200 to -1, Int.MAX_VALUE to 1, 4096 to 4096).forEach { (width, height) ->
            launcher.resize(client, width, height)
            launcher.assertBadRequest()
            assertSame(original, launcher.embeds[client.binder])
        }
        assertTrue(MapEmbedSurfaceControlHostShadow.resizes.isEmpty())
        launcher.resize(client, 640, 480)
        assertEquals(listOf(640 to 480), MapEmbedSurfaceControlHostShadow.resizes)
    }

    @Test fun repeatedReplacementKeepsOnlyOneDeathRecipient() = withService { launcher ->
        val client = launcher.trackedClient()
        repeat(50) {
            launcher.attach(client.messenger)
            assertEquals(1, client.binder.recipients.size)
            assertEquals(1, launcher.embeds.size)
        }
        assertEquals(50, client.binder.links)
        assertEquals(49, client.binder.unlinks)
        launcher.detach(client.messenger)
        assertTrue(client.binder.recipients.isEmpty())
        assertEquals(50, client.binder.unlinks)
        assertEquals(50, MapEmbedSurfaceControlHostShadow.releases)
    }

    @Test fun repeatedAttachAndDetachLeavesNoDeathRecipients() = withService { launcher ->
        val client = launcher.trackedClient()
        repeat(50) {
            launcher.attach(client.messenger)
            launcher.detach(client.messenger)
            assertTrue(client.binder.recipients.isEmpty())
            assertTrue(launcher.embeds.isEmpty())
        }
        assertEquals(client.binder.links, client.binder.unlinks)
    }

    @Test fun queuedDeathFromTheOldMapCannotReleaseItsReplacement() = withService { launcher ->
        val client = launcher.trackedClient()
        launcher.attach(client.messenger)
        val oldDeath = client.binder.recipients.single()
        launcher.attach(client.messenger)
        val replacement = launcher.embeds[client.binder]
        oldDeath.binderDied()
        shadowOf(Looper.getMainLooper()).idle()
        assertSame(replacement, launcher.embeds[client.binder])
        assertEquals(1, client.binder.recipients.size)
        assertEquals(1, MapEmbedSurfaceControlHostShadow.releases)
    }

    @Test fun clientDeathReleasesItsMapAndListeners() = withService { launcher ->
        val before = listenerCounts()
        val client = launcher.trackedClient()
        launcher.attach(client.messenger)
        client.binder.recipients.single().binderDied()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(launcher.embeds.isEmpty())
        assertTrue(client.binder.recipients.isEmpty())
        assertEquals(before, listenerCounts())
        assertEquals(1, MapEmbedSurfaceControlHostShadow.releases)
    }

    @Test fun turningSharingOffUnlinksDeathRecipients() = withService { launcher ->
        val client = launcher.trackedClient()
        launcher.attach(client.messenger)
        AirPlayPersistence.saveLauncherMapSharing(launcher.service, false)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(launcher.embeds.isEmpty())
        assertTrue(client.binder.recipients.isEmpty())
        assertEquals(1, client.binder.unlinks)
    }

    @Test fun serviceDestructionReleasesEveryClientEvenIfHostReleaseThrows() {
        lateinit var first: TrackedClient
        lateinit var second: TrackedClient
        val before = listenerCounts()
        withService { launcher ->
            first = launcher.trackedClient()
            second = launcher.trackedClient()
            launcher.attach(first.messenger)
            launcher.attach(second.messenger)
            MapEmbedSurfaceControlHostShadow.failure = MapEmbedSurfaceControlHostShadow.Failure.RELEASE
        }
        assertTrue(first.binder.recipients.isEmpty())
        assertTrue(second.binder.recipients.isEmpty())
        assertEquals(2, MapEmbedSurfaceControlHostShadow.releases)
        assertEquals(before, listenerCounts())
    }

    @Test fun failedDeathRegistrationDoesNotAllocateAHostOrKeepAReservation() = withService { launcher ->
        val client = launcher.trackedClient()
        client.binder.failLink = true
        launcher.attach(client.messenger)
        launcher.assertBadRequest()
        assertTrue(launcher.embeds.isEmpty())
        assertTrue(client.binder.recipients.isEmpty())
        assertEquals(0, MapEmbedSurfaceControlHostShadow.constructions)
        client.binder.failLink = false
        launcher.attach(client.messenger)
        assertEquals(MapEmbedService.MSG_ATTACHED, launcher.replies.last().what)
    }

    @Test fun hostFailuresReleasePartiallyCreatedMaps() = withService { launcher ->
        val before = listenerCounts()
        val client = launcher.trackedClient()
        listOf(
            MapEmbedSurfaceControlHostShadow.Failure.CONSTRUCTOR,
            MapEmbedSurfaceControlHostShadow.Failure.SET_VIEW,
            MapEmbedSurfaceControlHostShadow.Failure.SURFACE_PACKAGE,
        ).forEach { failure ->
            MapEmbedSurfaceControlHostShadow.failure = failure
            launcher.attach(client.messenger)
            launcher.assertBadRequest()
            assertTrue(launcher.embeds.isEmpty())
            assertTrue(client.binder.recipients.isEmpty())
            assertEquals(before, listenerCounts())
        }
        assertEquals(3, client.binder.unlinks)
        assertEquals(2, MapEmbedSurfaceControlHostShadow.releases)
        MapEmbedSurfaceControlHostShadow.failure = null
        launcher.attach(client.messenger)
        assertEquals(MapEmbedService.MSG_ATTACHED, launcher.replies.last().what)
    }

    @Test fun failedReplacementReleasesOnlyTheCandidate() = withService { launcher ->
        val client = launcher.trackedClient()
        launcher.attach(client.messenger)
        val original = launcher.embeds[client.binder]
        val before = listenerCounts()
        MapEmbedSurfaceControlHostShadow.failure = MapEmbedSurfaceControlHostShadow.Failure.SET_VIEW
        launcher.attach(client.messenger)
        launcher.assertBadRequest()
        assertSame(original, launcher.embeds[client.binder])
        assertEquals(1, client.binder.recipients.size)
        assertEquals(before, listenerCounts())
        assertEquals(1, MapEmbedSurfaceControlHostShadow.releases)
    }

    @Test fun resizeFailureReleasesTheFailedHost() = withService { launcher ->
        val before = listenerCounts()
        val client = launcher.trackedClient()
        launcher.attach(client.messenger)
        MapEmbedSurfaceControlHostShadow.failure = MapEmbedSurfaceControlHostShadow.Failure.RELAYOUT
        launcher.resize(client.messenger, 640, 480)
        launcher.assertBadRequest()
        assertTrue(launcher.embeds.isEmpty())
        assertTrue(client.binder.recipients.isEmpty())
        assertEquals(before, listenerCounts())
        assertEquals(1, MapEmbedSurfaceControlHostShadow.releases)
    }

    @Test fun failedReplyReleasesTheNewHost() = withService { launcher ->
        val before = listenerCounts()
        val client = launcher.trackedClient()
        client.binder.failSend = true
        launcher.attach(client.messenger)
        assertTrue(launcher.embeds.isEmpty())
        assertTrue(client.binder.recipients.isEmpty())
        assertEquals(before, listenerCounts())
        assertEquals(1, MapEmbedSurfaceControlHostShadow.releases)
    }

    @Test fun anotherUidCannotReplaceResizeOrDetachAnExistingMap() = withService { launcher ->
        val client = launcher.client()
        launcher.attach(client)
        val original = launcher.embeds[client.binder]
        ShadowBinder.setCallingUid(Binder.getCallingUid() + 1)
        launcher.attach(client)
        launcher.assertBadRequest()
        launcher.resize(client, 640, 480)
        launcher.assertBadRequest()
        launcher.detach(client)
        launcher.assertBadRequest()
        assertSame(original, launcher.embeds[client.binder])
        assertTrue(MapEmbedSurfaceControlHostShadow.resizes.isEmpty())
    }

    private fun listenerCounts(): Pair<Int, Int> {
        fun count(name: String) = (MapMirrors::class.java.getDeclaredField(name).apply {
            isAccessible = true
        }.get(MapMirrors) as Collection<*>).size
        return count("streamListeners") to count("aspectListeners")
    }
}
