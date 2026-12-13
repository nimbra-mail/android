package com.riangle.nimbra.model

import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.core.AccountPhoto
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.engine.MailError
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Account pictures (chosen, removed, the provider's) and the user's own mail wearing them: own
 * copies always, received mail only on `pass` (iOS: AccountPicturesTests). No network.
 */
class AccountPicturesTest {
    private val photo = SamplePicture(0x336699, SamplePicture.Mark.Person).png(96)

    private suspend fun app(engine: SettingsEngine, scope: TestScope) = settingsModel(engine, scope).also { it.start() }

    private fun AppModel.show(key: SenderPictureKey) = SenderPictureSlot().also { pictures.show(key, it) }

    // The user's own mail

    @Test fun ownMailWearsTheAccountPictureOnlyWhereItMay() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.keptPhotos["g1"] = photo
        val app = app(engine, this)
        val sent = app.show(SenderPictureKey("ana@gmail.com", Authenticity.UNKNOWN, 64u, ownCopy = true))
        val toSelf = app.show(SenderPictureKey("ana@gmail.com", Authenticity.PASS, 64u))
        val forged = app.show(SenderPictureKey("ana@gmail.com", Authenticity.FAIL, 32u))
        val unchecked = app.show(SenderPictureKey("ana@gmail.com", Authenticity.UNKNOWN, 128u))
        app.pictures.settled()

        assertNotNull(sent.image)
        assertNotNull(toSelf.image)
        // A "From: me" that did not pass never wears the user's picture.
        assertNull(forged.image)
        assertNull(unchecked.image)
    }

    @Test fun choosingAPictureShowsItOnTheUsersOwnMail() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val app = app(engine, this)
        val sent = app.show(SenderPictureKey("ana@gmail.com", Authenticity.UNKNOWN, 64u, ownCopy = true))
        app.pictures.settled()
        assertNull(sent.image)

        app.keepAccountPicture("g1", photo)
        app.pictures.settled()
        assertNotNull(sent.image)
        assertNotNull(app.state.value.accountPictures.photos["g1"])
        assertEquals(setOf("g1"), app.state.value.accountPictures.chosen)
        assertFalse(app.state.value.accountPictures.isChanging)
    }

    // Choosing and removing

    @Test fun removingAChosenPictureBringsBackTheProvidersPhoto() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.keptPhotos["g1"] = photo
        engine.photos["g1"] = AccountPhoto.Image(photo)
        val app = app(engine, this)
        app.loadAccountPhotos()
        assertTrue(app.state.value.accountPictures.chosen.isEmpty())

        app.keepAccountPicture("g1", SamplePicture(0x993366, SamplePicture.Mark.Square).png(256))
        assertNotNull(engine.chosenPictures["g1"])
        assertEquals(setOf("g1"), app.state.value.accountPictures.chosen)

        app.removeAccountPicture("g1")
        assertNull(engine.chosenPictures["g1"])
        assertTrue(app.state.value.accountPictures.chosen.isEmpty())
        // The provider's photo shows again.
        assertNotNull(app.state.value.accountPictures.photos["g1"])
    }

    @Test fun aFileThatIsNoPictureSaysSoAndKeepsNothing() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val app = app(engine, this)
        app.keepAccountPicture("g1", "not a picture".toByteArray())
        assertEquals(MailError.Worded(R.string.picture_unreadable), app.state.value.alert)
        assertFalse(engine.base.calls.any { it.startsWith("setAccountPicture") })
        assertTrue(app.state.value.accountPictures.chosen.isEmpty())
    }

    @Test fun aChosenPictureStaysWhenTheProviderHasNone() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.chosenPictures["g1"] = photo
        engine.photos["g1"] = AccountPhoto.NoPhoto
        val app = app(engine, this)
        app.loadAccountPhotos()
        assertNotNull(app.state.value.accountPictures.photos["g1"])
        assertEquals(setOf("g1"), app.state.value.accountPictures.chosen)
    }

    @Test fun theProviderIsAskedOnceARun() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val app = app(engine, this)
        app.loadAccountPhotos()
        app.loadAccountPhotos()
        assertEquals(1, engine.base.calls.count { it == "accountPhoto g1" })
    }

    @Test fun anOlderMicrosoftSignInAsksToSignInAgain() = runTest {
        val microsoft = Account("m1", "ana@contoso.com", AccountKind.MICROSOFT, true, emptyList())
        val engine = SettingsEngine(FakeEngine(listOf(microsoft)))
        engine.photos["m1"] = AccountPhoto.NotAllowed
        val app = app(engine, this)
        app.loadAccountPhotos()
        assertEquals(setOf("m1"), app.state.value.accountPictures.notAllowed)

        // Signed in again: the photo comes.
        engine.photos["m1"] = AccountPhoto.Image(photo)
        engine.keptPhotos["m1"] = photo
        app.askAccountPhoto("m1")
        assertTrue(app.state.value.accountPictures.notAllowed.isEmpty())
        assertNotNull(app.state.value.accountPictures.photos["m1"])
    }

    @Test fun aRemovedAccountTakesItsPictureWithIt() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail, FakeEngine.imap)))
        engine.keptPhotos["g1"] = photo
        val app = app(engine, this)
        app.loadAccountPhotos()
        assertNotNull(app.state.value.accountPictures.photos["g1"])
        app.removeAccountNow("g1")
        assertNull(app.state.value.accountPictures.photos["g1"])
    }
}
