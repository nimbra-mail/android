package com.riangle.nimbra.model

import com.riangle.nimbra.core.AvatarSource
import com.riangle.nimbra.core.AvatarSourceId
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.SenderPictureRequest
import com.riangle.nimbra.engine.MailError
import java.util.concurrent.Semaphore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Senders' pictures: kept first, the network four at a time, misses and failures, the sources (iOS: SenderPicturesTests). */
@OptIn(ExperimentalCoroutinesApi::class)
class SenderPicturesTest {
    private fun key(address: String, authenticity: Authenticity = Authenticity.UNKNOWN) = SenderPictureKey(address, authenticity, 64u)

    /** Shows [key] as an avatar would, and returns the slot it draws from. */
    private fun AppModel.show(key: SenderPictureKey) = SenderPictureSlot().also { pictures.show(key, it) }

    private suspend fun app(engine: SettingsEngine, scope: TestScope) = settingsModel(engine, scope).also { it.start() }

    // Looking up

    @Test fun keptPicturesComeFirstInOneReadAndOnlyTheRestAreAsked() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.keptPictures["kept@example.com"] = SettingsEngine.picture()
        engine.pictures["new@example.com"] = SettingsEngine.picture()
        // As on the main thread: the avatars of a frame show before the read runs.
        val app = settingsModel(engine, this, queued = true)
        app.start()
        runCurrent()
        val kept = app.show(key("kept@example.com"))
        val new = app.show(key("new@example.com"))
        val nobody = app.show(key("nobody@example.com"))
        app.pictures.settled()

        assertNotNull(kept.image)
        assertNotNull(new.image)
        assertNull(nobody.image)
        assertEquals(listOf("cachedSenderPictures 3"), engine.base.calls.filter { it.startsWith("cachedSenderPictures") })
        assertEquals(setOf("new@example.com", "nobody@example.com"), engine.pictureRequests.map { it.address }.toSet())
    }

    @Test fun atMostFourAreAskedAtOnceAndAvatarsThatWentAwayAreNot() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val gate = Semaphore(0)
        val started = Channel<String>(Channel.UNLIMITED)
        engine.pictureGate = gate
        engine.pictureStarted = started
        // The engine on threads of its own, so four calls wait at the gate side by side; the
        // model's own work queued on the test's thread, as on the main thread, so the pictures'
        // bookkeeping never runs on two threads at once.
        val app = settingsModel(engine, this, dispatcher = Dispatchers.IO, queued = true)
        app.start()
        runCurrent()
        val keys = (1..6).map { key("person$it@example.com") }
        val slots = keys.map { app.show(it) }

        // The four asked first are held; the two still waiting go off screen.
        val first = withContext(Dispatchers.Default) { withTimeout(10_000) { (1..4).map { started.receive() }.toSet() } }
        keys.zip(slots).filter { it.first.address !in first }.forEach { (key, slot) -> app.pictures.hide(key, slot) }
        gate.release(4)
        // Joined on the test's thread: the answers come back through its queue.
        app.pictures.settled()

        assertEquals(4, engine.pictureRequests.size)
        assertEquals(first, engine.pictureRequests.map { it.address }.toSet())
        assertEquals(4, engine.mostPicturesAsking.get())
    }

    @Test fun theMailsAuthenticityIsAskedWithAsItIsAndAFailedOneNeverSharesAPicture() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.pictures["boss@example.com"] = SettingsEngine.picture(AvatarSourceId.BUSINESS)
        val app = app(engine, this)
        val genuine = SenderPictureKey.of("Boss@Example.com", Authenticity.PASS, points = 40f, scale = 3f)!!
        val forged = SenderPictureKey.of("boss@example.com", Authenticity.FAIL, points = 40f, scale = 3f)!!

        val genuineSlot = app.show(genuine)
        app.pictures.settled()
        val forgedSlot = app.show(forged)
        app.pictures.settled()

        assertEquals(listOf(Authenticity.PASS, Authenticity.FAIL), engine.pictureRequests.map { it.authenticity })
        assertTrue(engine.pictureRequests.all { it.address == "boss@example.com" && it.pixels == 128u })
        assertNotNull(genuineSlot.image)
        assertNull(forgedSlot.image)
    }

    @Test fun eachParticipantIsJudgedByTheirOwnLatestMessage() {
        val ana = com.riangle.nimbra.core.Person("Ana", "ana@example.com")
        val ben = com.riangle.nimbra.core.Person("Ben", "ben@example.com")
        val cleo = com.riangle.nimbra.core.Person("Cleo", "cleo@example.com")
        val thread = OpenedThread(
            FakeEngine.row("t1"),
            listOf(
                FakeEngine.message("m1", from = ana, authenticity = Authenticity.FAIL),
                FakeEngine.message("m2", from = ben, authenticity = Authenticity.FAIL),
                FakeEngine.message("m3", from = com.riangle.nimbra.core.Person("Ana", "ANA@example.com"), authenticity = Authenticity.PASS),
            ),
        )
        assertEquals(Authenticity.PASS, thread.senderAuthenticity(ana))
        assertEquals(Authenticity.FAIL, thread.senderAuthenticity(ben))
        assertEquals(Authenticity.UNKNOWN, thread.senderAuthenticity(cleo))
    }

    @Test fun aMissingPictureWaitsADayAndAFailureIsAskedAgain() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val app = app(engine, this)
        var now = 1_800_000_000_000
        app.pictures.now = { now }
        val missing = key("missing@example.com")
        val failing = key("failing@example.com")
        val missingSlot = SenderPictureSlot()
        val failingSlot = SenderPictureSlot()

        app.pictures.show(missing, missingSlot)
        app.pictures.settled()
        engine.fail("senderPicture", NimbraException.Offline())
        app.pictures.show(failing, failingSlot)
        app.pictures.settled()
        // A picture's failure says nothing about the account.
        assertFalse(app.state.value.isOffline)

        for ((key, slot) in listOf(missing to missingSlot, failing to failingSlot)) {
            app.pictures.hide(key, slot)
            app.pictures.show(key, slot)
        }
        app.pictures.settled()
        fun asked(key: SenderPictureKey) = engine.base.calls.count { it == "senderPicture ${key.address}" }
        assertEquals(1, asked(missing))
        assertEquals(2, asked(failing))

        now += SenderPictures.MISSING_FOR_MS
        app.pictures.hide(missing, missingSlot)
        app.pictures.show(missing, missingSlot)
        app.pictures.settled()
        assertEquals(2, asked(missing))
    }

    @Test fun aPictureThatCouldNotBeAskedIsAskedAgainOnRetry() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.pictures["ana@example.com"] = SettingsEngine.picture()
        val app = app(engine, this)
        engine.fail("senderPicture", NimbraException.Offline())
        val ana = app.show(key("ana@example.com"))
        app.pictures.settled()
        val gone = key("gone@example.com")
        engine.fail("senderPicture", NimbraException.Offline())
        val goneSlot = app.show(gone)
        app.pictures.settled()
        app.pictures.hide(gone, goneSlot)
        assertNull(ana.image)

        app.pictures.retry()
        app.pictures.settled()
        assertNotNull(ana.image)
        assertEquals(1, engine.base.calls.count { it == "senderPicture gone@example.com" })
    }

    @Test fun sizesSnapToTheKeptOnes() {
        val cases = listOf(
            Triple(40f, 3f, 128u), Triple(20f, 2f, 64u), Triple(16f, 1f, 32u), Triple(10f, 3f, 32u),
            Triple(64f, 3f, 256u), Triple(100f, 3f, 512u), Triple(200f, 3f, 512u), Triple(24f, 0f, 32u),
        )
        for ((points, scale, pixels) in cases) assertEquals("$points at $scale", pixels, SenderPictureKey.pixels(points, scale))
    }

    @Test fun someoneWithoutAnAddressAsksForNothing() {
        assertNull(SenderPictureKey.of("", Authenticity.PASS, points = 40f, scale = 3f))
        assertEquals("ana@example.com", SenderPictureKey.of(" Ana@Example.com ", Authenticity.PASS, points = 40f, scale = 3f)?.address)
    }

    // Sources

    @Test fun aMoveIsKeptAndARefusedOneGoesBack() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val app = app(engine, this)
        app.loadAvatarSources()
        val ids = { sources: List<AvatarSource> -> sources.map { it.id } }

        // Contacts is off: not listed, and it keeps its place through a move.
        assertEquals(listOf(AvatarSourceId.BUSINESS, AvatarSourceId.GRAVATAR, AvatarSourceId.WEBSITE, AvatarSourceId.GOOGLE), ids(app.state.value.shownAvatarSources))
        app.moveAvatarSources(2, 0)
        assertEquals(listOf(AvatarSourceId.WEBSITE, AvatarSourceId.BUSINESS, AvatarSourceId.GRAVATAR, AvatarSourceId.GOOGLE), ids(app.state.value.shownAvatarSources))
        val moved = listOf(AvatarSourceId.APPLE, AvatarSourceId.WEBSITE, AvatarSourceId.BUSINESS, AvatarSourceId.GRAVATAR, AvatarSourceId.GOOGLE)
        assertEquals(moved, ids(app.state.value.settings.avatarSources))
        assertEquals(moved, ids(engine.sources))

        engine.fail("setAvatarSources", NimbraException.Failed("Disk full"))
        app.moveAvatarSources(0, 2)
        assertEquals(moved, ids(app.state.value.settings.avatarSources))
        assertEquals(MailError.Failed("Disk full"), app.state.value.alert)

        app.moveAvatarSources(1, 1)
        assertEquals(2, engine.base.calls.count { it == "setAvatarSources" })
    }

    @Test fun aSwitchIsKeptAndARefusedOneGoesBack() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val app = app(engine, this)
        app.loadAvatarSources()

        app.switchAvatarSource(AvatarSourceId.WEBSITE, true)
        assertEquals(true, engine.sources.first { it.id == AvatarSourceId.WEBSITE }.enabled)

        engine.fail("setAvatarSources", NimbraException.Failed("Disk full"))
        app.switchAvatarSource(AvatarSourceId.GRAVATAR, true)
        assertEquals(false, app.state.value.settings.avatarSources.first { it.id == AvatarSourceId.GRAVATAR }.enabled)
        assertEquals(MailError.Failed("Disk full"), app.state.value.alert)
    }

    @Test fun everySourceCanBeOffAndPicturesOnScreenAreLookedUpAgain() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.pictures["ana@example.com"] = SettingsEngine.picture()
        val app = app(engine, this)
        app.loadAvatarSources()
        val ana = app.show(key("ana@example.com"))
        app.pictures.settled()
        assertNotNull(ana.image)

        // The engine finds nothing once the sources are off.
        engine.pictures.clear()
        for (source in app.state.value.settings.avatarSources) app.switchAvatarSource(source.id, false)
        app.pictures.settled()
        assertTrue(app.state.value.settings.avatarSources.none { it.enabled })
        assertTrue(engine.sources.none { it.enabled })
        assertNull(ana.image)
        assertTrue(engine.pictureRequests.size > 1)
    }

    @Test fun aPictureStaysWhileItsSourceIsOnAndGoesAtOnceWhenItIsTurnedOff() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.keptPictures["ana@example.com"] = SettingsEngine.picture(AvatarSourceId.GRAVATAR)
        val app = app(engine, this)
        app.loadAvatarSources()
        // Gravatar is off until the user turns it on.
        app.switchAvatarSource(AvatarSourceId.GRAVATAR, true)
        val ana = app.show(key("ana@example.com"))
        app.pictures.settled()
        assertNotNull(ana.image)

        // Website icons are on now and cannot be asked: Gravatar's picture stays.
        engine.keptPictures.clear()
        engine.base.failing["senderPicture"] = NimbraException.Offline()
        app.switchAvatarSource(AvatarSourceId.WEBSITE, true)
        app.pictures.settled()
        assertNotNull(ana.image)

        app.switchAvatarSource(AvatarSourceId.GRAVATAR, false)
        assertNull(ana.image)
    }

    // Privacy

    @Test fun clearingKeptMailForgetsThePictures() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.keptPictures["ana@example.com"] = SettingsEngine.picture()
        val app = app(engine, this)
        val ana = app.show(key("ana@example.com"))
        app.pictures.settled()
        assertNotNull(ana.image)

        app.clearKeptMailNow()
        app.pictures.settled()
        assertTrue("clearAvatarCache" in engine.base.calls)
        assertTrue("clearKeptMail" in engine.base.calls)
        assertNull(ana.image)
    }

    // Sample

    @Test fun theSampleMailShowsSomePicturesAndSomeInitials() {
        val engine = SampleEngine()
        val requests = listOf(SampleData.stripe, SampleData.mira, SampleData.ana).map { SenderPictureRequest(it.address, Authenticity.PASS, 64u) }
        // The engine's defaults: logos only until Gravatar is turned on.
        assertEquals(listOf(AvatarSourceId.BUSINESS, null, null), engine.cachedSenderPictures(requests).map { it?.source })
        engine.setAvatarSources(engine.avatarSources().map { AvatarSource(it.id, it.id != AvatarSourceId.WEBSITE && it.id != AvatarSourceId.GOOGLE) })
        assertEquals(listOf(AvatarSourceId.BUSINESS, AvatarSourceId.GRAVATAR, null), engine.cachedSenderPictures(requests).map { it?.source })
        assertEquals(listOf(null), engine.cachedSenderPictures(listOf(SenderPictureRequest(SampleData.stripe.address, Authenticity.FAIL, 64u))))
    }

    @Test fun theSamplesPicturesArePngsOfTheSizeAsked() {
        val png = SamplePicture(0x336699, SamplePicture.Mark.Person).png(48)
        assertTrue(ContactThumbnail.isPngOrJpeg(png))
        // IHDR: the width and height, big-endian, after the signature and the chunk's length and type.
        val width = java.nio.ByteBuffer.wrap(png, 16, 4).int
        val height = java.nio.ByteBuffer.wrap(png, 20, 4).int
        assertEquals(48, width)
        assertEquals(48, height)
    }
}
