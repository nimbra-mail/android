package com.riangle.nimbra.model

import com.riangle.nimbra.core.AvatarSourceId
import com.riangle.nimbra.core.ContactEmail
import com.riangle.nimbra.core.FoundPerson
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The phone's contacts, as on the Mac: off until turned on (the only time Android is asked),
 * what keeps them from working with the way to fix it, syncing them to the engine, the switch
 * kept on the phone, and Clear and the last sign-out turning it off (iOS: SystemContactsTests,
 * AppleContactsSettingsTests).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SystemContactsTest {
    private val ben = SettingsEngine.card("1", "ben@example.com")

    /** Contacts on their own, with a fake engine, on the test's clock. */
    private fun TestScope.contacts(
        source: FakeContactSource,
        settings: DeviceSettings = DeviceSettings(),
        isOn: Boolean? = true,
    ): Pair<SystemContacts, SettingsEngine> {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val contacts = SystemContacts(source, settings, { scope }, isOn = isOn)
        contacts.attach(EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined))
        return contacts to engine
    }

    private val SettingsEngine.calls get() = base.calls

    // Access

    @Test fun theLaunchNeverAsksForAccessAndForgetsCardsNotAllowed() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val source = FakeContactSource(ContactsAccess.NotDetermined, listOf(ben))
        val app = settingsModel(engine, this, source, contactsOn = true)
        app.start()

        val keeping = launch { app.keepSystemContactsCurrent() }
        runCurrent()
        assertTrue("clearSystemContacts" in engine.calls)
        keeping.cancel()

        assertEquals(0, source.requests)
        assertEquals(0, source.reads)
        assertEquals(ContactsAccess.NotDetermined, app.state.value.contacts.access)
    }

    @Test fun turningItOnAsksAndroidOnceAndReadsWhatWasAllowed() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val source = FakeContactSource(ContactsAccess.NotDetermined, listOf(ben))
        val app = settingsModel(engine, this, source)
        app.start()
        assertFalse(app.state.value.contacts.isOn)

        app.switchSystemContacts(true)

        assertTrue(app.state.value.contacts.isOn)
        assertEquals(1, source.requests)
        assertEquals(ContactsAccess.Authorized, app.state.value.contacts.access)
        assertEquals(listOf("1"), engine.systemContacts.map { it.identifier })
        assertEquals(1, app.state.value.contacts.kept)
    }

    @Test fun refusedAccessLeavesItOffAndReadsNothing() = runTest {
        val source = FakeContactSource(ContactsAccess.NotDetermined, listOf(ben)).apply { answer = ContactsAccess.Denied }
        val (contacts, engine) = contacts(source, isOn = null)

        contacts.setOn(true)

        assertEquals(1, source.requests)
        assertEquals(ContactsAccess.Denied, contacts.state.value.access)
        assertFalse(contacts.state.value.isOn)
        assertEquals(ContactsState.Problem.NotAllowed, contacts.state.value.problem)
        assertEquals(0, source.reads)
        assertFalse(engine.calls.any { it.startsWith("setSystemContacts") })

        // Refused, it cannot be turned on, and Android is not asked again.
        contacts.setOn(true)
        assertFalse(contacts.state.value.isOn)
        assertEquals(1, source.requests)
    }

    // Syncing

    @Test fun theAccountsAddressesMarkTheUsersOwnCard() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail, FakeEngine.imap)))
        val source = FakeContactSource(cards = listOf(SettingsEngine.card("me", " ANA@gmail.com ", "ana@home.example"), ben))
        val app = settingsModel(engine, this, source, contactsOn = true)
        app.start()

        val keeping = launch { app.keepSystemContactsCurrent() }
        runCurrent()
        keeping.cancel()

        val handed = engine.systemContacts
        assertEquals(listOf(true, false), handed.map { it.isMe })
        assertEquals("ANA@gmail.com", handed.first().emails.first().address)
        assertEquals(setOf("ana@gmail.com", "ana@example.org"), source.myAddresses)
    }

    @Test fun syncsAskedForDuringARunAreOneMoreRead() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        val started = Channel<Int>(Channel.UNLIMITED)
        source.readStarted = started
        source.hold()
        val (contacts, engine) = contacts(source)

        val first = launch { contacts.sync() }
        runCurrent()
        assertNotNull(started.tryReceive().getOrNull())
        val second = launch { contacts.sync() }
        val third = launch { contacts.sync() }
        runCurrent()
        assertTrue(contacts.syncAgain)
        assertTrue(contacts.state.value.isSyncing)
        source.release()
        runCurrent()
        first.join()
        second.join()
        third.join()

        assertEquals(2, source.reads)
        assertEquals(listOf("setSystemContacts 1", "setSystemContacts 1"), engine.calls)
        assertFalse(contacts.state.value.isSyncing)
    }

    @Test fun aBurstOfChangesIsReadOnceTheCardsAreQuiet() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        val (contacts, engine) = contacts(source)

        contacts.storeChanged()
        contacts.storeChanged()
        contacts.storeChanged()
        advanceTimeBy(1_000)
        contacts.storeChanged()
        advanceTimeBy(1_000)
        assertEquals(0, source.reads)

        advanceTimeBy(SystemContacts.SETTLE_MS + 1)
        contacts.settled()

        assertEquals(1, source.reads)
        assertEquals(listOf("setSystemContacts 1"), engine.calls)
    }

    @Test fun aChangeToTheCardsIsWatchedWhileItKeepsCurrent() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        val (contacts, engine) = contacts(source)
        val keeping = launch { contacts.keepCurrent() }
        runCurrent()
        assertEquals(1, source.reads)

        source.cards = listOf(ben, SettingsEngine.card("2", "cleo@example.com"))
        source.watcher!!()
        advanceTimeBy(SystemContacts.SETTLE_MS + 1)
        contacts.settled()
        assertEquals(listOf("setSystemContacts 1", "setSystemContacts 2"), engine.calls)

        keeping.cancel()
        runCurrent()
        assertNull(source.watcher)
    }

    @Test fun accessTakenAwayForgetsTheCardsOnce() = runTest {
        for (access in listOf(ContactsAccess.Denied, ContactsAccess.Unavailable)) {
            val source = FakeContactSource(cards = listOf(ben))
            val (contacts, engine) = contacts(source)
            contacts.sync()
            assertEquals(1, engine.systemContacts.size)

            source.access = access
            contacts.sync()
            contacts.sync()

            assertEquals(access, contacts.state.value.access)
            assertEquals(listOf("setSystemContacts 1", "clearSystemContacts"), engine.calls)
            assertTrue(engine.systemContacts.isEmpty())
            assertEquals(0, contacts.state.value.kept)
            assertEquals(1, source.reads)
        }
    }

    @Test fun accessTakenAwayDuringAReadKeepsNothingOfIt() = runTest {
        val source = FakeContactSource(cards = listOf(ben)).apply { accessDuringRead = ContactsAccess.Denied }
        val (contacts, engine) = contacts(source)

        contacts.sync()

        assertEquals(1, source.reads)
        assertEquals(listOf("clearSystemContacts"), engine.calls)
    }

    @Test fun accessGivenAgainAfterAClearReadsAndForgetsAgainLater() = runTest {
        val source = FakeContactSource(ContactsAccess.Denied, listOf(ben))
        val (contacts, engine) = contacts(source)
        contacts.sync()
        source.access = ContactsAccess.Authorized
        contacts.sync()
        source.access = ContactsAccess.Denied
        contacts.sync()

        assertEquals(listOf("clearSystemContacts", "setSystemContacts 1", "clearSystemContacts"), engine.calls)
    }

    @Test fun aFailedWriteIsTriedAgainOnTheNextSync() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        val (contacts, engine) = contacts(source)
        engine.fail("setSystemContacts", NimbraException.Invalid("Disk full."))

        contacts.sync()
        assertNull(contacts.state.value.kept)
        contacts.sync()

        assertEquals(listOf("setSystemContacts 1", "setSystemContacts 1"), engine.calls)
        assertEquals(1, contacts.state.value.kept)
    }

    @Test fun picturesAreLookedUpAgainOnlyWhenTheCardsChanged() = runTest {
        val source = FakeContactSource(cards = listOf(SettingsEngine.card("1", "ben@example.com", thumbnail = SettingsEngine.png)))
        val (contacts, _) = contacts(source)
        var changes = 0
        contacts.changed = { changes += 1 }

        contacts.sync()
        contacts.sync()
        assertEquals(1, changes)

        source.cards = source.cards + SettingsEngine.card("2", "cleo@example.com")
        contacts.sync()
        assertEquals(2, changes)

        source.access = ContactsAccess.Denied
        contacts.sync()
        assertEquals(3, changes)
    }

    @Test fun noEngineYetReadsNothing() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val contacts = SystemContacts(source, DeviceSettings(), { scope }, isOn = true)

        contacts.sync()

        assertEquals(0, source.reads)
        assertFalse(contacts.state.value.isSyncing)
    }

    // The switch

    @Test fun offForgetsTheCardsAndReadsNothingMore() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        val (contacts, engine) = contacts(source)
        contacts.sync()
        assertEquals(1, engine.systemContacts.size)

        contacts.setOn(false)
        assertFalse(contacts.state.value.isOn)
        assertFalse(contacts.state.value.isReading)
        assertTrue(engine.systemContacts.isEmpty())
        assertEquals(0, contacts.state.value.kept)

        // The app coming back to the front reads nothing.
        contacts.sync()
        assertEquals(1, source.reads)
        assertEquals(listOf("setSystemContacts 1", "clearSystemContacts"), engine.calls)
    }

    @Test fun onReadsTheCardsAgain() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        val (contacts, engine) = contacts(source)
        contacts.setOn(false)
        source.cards = source.cards + SettingsEngine.card("2", "cleo@example.com")

        contacts.setOn(true)

        assertTrue(contacts.state.value.isReading)
        assertEquals(1, source.reads)
        assertEquals(listOf("clearSystemContacts", "setSystemContacts 2"), engine.calls)
        assertEquals(2, contacts.state.value.kept)
    }

    @Test fun switchedOffDuringAReadKeepsNothingOfIt() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        source.hold()
        val (contacts, engine) = contacts(source)

        val reading = launch { contacts.sync() }
        runCurrent()
        val switching = launch { contacts.setOn(false) }
        runCurrent()
        assertFalse(contacts.state.value.isOn)
        source.release()
        runCurrent()
        reading.join()
        switching.join()

        assertEquals(1, source.reads)
        assertEquals(listOf("clearSystemContacts"), engine.calls)
    }

    @Test fun itIsOffUntilTurnedOnAndTheSwitchIsKeptOnThePhone() = runTest {
        val settings = DeviceSettings()
        val source = FakeContactSource()
        assertFalse(SystemContacts(source, settings, { this }).state.value.isOn)

        val (contacts, _) = contacts(source, settings, isOn = null)
        contacts.setOn(true)
        assertTrue(settings.contactsOn)
        assertTrue(SystemContacts(source, settings, { this }).state.value.isOn)

        contacts.setOn(false)
        assertFalse(SystemContacts(source, settings, { this }).state.value.isOn)
    }

    @Test fun whileOffTheLaunchReadsAndWritesNothing() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val source = FakeContactSource(cards = listOf(ben))
        val app = settingsModel(engine, this, source)
        app.start()

        app.keepSystemContactsCurrent()

        assertEquals(0, source.reads)
        assertEquals(0, source.requests)
        assertFalse(engine.calls.any { "SystemContacts" in it })
    }

    // Problems

    @Test fun deniedSaysSoAndCanOnlyBeTurnedOff() = runTest {
        val source = FakeContactSource(cards = listOf(ben))
        val (contacts, engine) = contacts(source)
        contacts.sync()
        assertNull(contacts.state.value.problem)

        // Taken away in the system's settings: the cards go, the switch can still go off.
        source.access = ContactsAccess.Denied
        contacts.sync()
        assertEquals(ContactsState.Problem.NotAllowed, contacts.state.value.problem)
        assertFalse(contacts.state.value.canTurnOn)
        assertTrue(engine.systemContacts.isEmpty())
        contacts.setOn(false)
        assertFalse(contacts.state.value.isOn)
        contacts.setOn(true)
        assertFalse(contacts.state.value.isOn)
        assertEquals(0, source.requests)
    }

    @Test fun noContactsOnThePhoneIsNotAvailable() = runTest {
        val (contacts, _) = contacts(FakeContactSource(ContactsAccess.Unavailable))
        assertEquals(ContactsState.Problem.Unavailable, contacts.state.value.problem)
        assertFalse(contacts.state.value.canTurnOn)
    }

    @Test fun aReadThatFailedOffersTryAgain() = runTest {
        val source = FakeContactSource(cards = listOf(ben)).apply { failsReading = true }
        val (contacts, engine) = contacts(source)

        contacts.sync()
        assertEquals(ContactsState.Problem.ReadFailed, contacts.state.value.problem)
        assertFalse("setSystemContacts 1" in engine.calls)

        source.failsReading = false
        contacts.retry()
        assertNull(contacts.state.value.problem)
        assertEquals(1, contacts.state.value.kept)
    }

    // The app

    @Test fun offTakesTheirPhotosAndPeopleAtOnce() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        engine.keptPictures["ben@example.com"] = SettingsEngine.picture(AvatarSourceId.APPLE)
        val source = FakeContactSource(cards = listOf(ben))
        val app = settingsModel(engine, this, source, contactsOn = true)
        app.start()
        app.systemContacts.sync()
        val slot = SenderPictureSlot()
        app.pictures.show(SenderPictureKey("ben@example.com", com.riangle.nimbra.core.Authenticity.UNKNOWN, 64u), slot)
        app.pictures.settled()
        assertNotNull(slot.image)
        app._state.update { it.copy(search = it.search.copy(people = listOf(FoundPerson("Person 1", "ben@example.com", "", true)))) }

        // The engine has no photo for Ben once his card is forgotten.
        engine.keptPictures.clear()
        app.switchSystemContacts(false)

        assertNull(slot.image)
        assertTrue(app.state.value.search.people.isEmpty())
        assertTrue("clearSystemContacts" in engine.calls)
        app.pictures.settled()
        assertNull(slot.image)
    }

    @Test fun clearingKeptMailForgetsTheCardsAndTurnsItOff() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val source = FakeContactSource(cards = listOf(ben))
        val app = settingsModel(engine, this, source, contactsOn = true)
        app.start()
        app.systemContacts.sync()
        assertTrue(app.state.value.contactsAreOn)

        app.clearKeptMailNow()

        assertFalse(app.state.value.contacts.isOn)
        assertFalse(app.state.value.contactsAreOn)
        assertTrue(engine.systemContacts.isEmpty())
        assertFalse(app.state.value.settings.isClearingKeptMail)
    }

    @Test fun signingOutOfTheLastAccountTurnsItOff() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val source = FakeContactSource(cards = listOf(ben))
        val app = settingsModel(engine, this, source, contactsOn = true)
        app.start()
        app.systemContacts.sync()

        app.removeAccountNow("g1")

        assertEquals(Phase.Welcome, app.state.value.phase)
        assertFalse(app.state.value.contacts.isOn)
        assertTrue("clearSystemContacts" in engine.calls)
    }

    @Test fun contactsShowInProfilePicturesOnlyWhileTheyAreRead() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.gmail)))
        val app = settingsModel(engine, this, FakeContactSource(cards = listOf(ben)), contactsOn = true)
        app.start()
        app.loadAvatarSources()
        assertEquals(AvatarSourceId.APPLE, app.state.value.shownAvatarSources.first().id)
        app.switchSystemContacts(false)
        assertFalse(app.state.value.shownAvatarSources.any { it.id == AvatarSourceId.APPLE })
    }

    // Cards

    @Test fun aCardKeepsItsAddressesInOrderTrimmedAndAtMostTen() {
        val addresses = listOf(" ", "first@example.com ") + (2..12).map { "a$it@example.com" }
        val card = SystemContacts.card("1", "Ben Ode", "Ben", "Ode", "", "", addresses.map { ContactEmail(it, "Home") }, null, emptySet())!!
        assertEquals(SystemContacts.MOST_ADDRESSES, card.emails.size)
        assertEquals(ContactEmail("first@example.com", "Home"), card.emails.first())
        assertFalse(card.isMe)
    }

    @Test fun aCardWithoutAnAddressIsLeftOut() {
        assertNull(SystemContacts.card("1", "Ben Ode", "Ben", "Ode", "", "", listOf(ContactEmail("  ", "Home")), null, emptySet()))
    }

    @Test fun theUsersOwnCardHasOneOfTheirAddresses() {
        for ((address, isMe) in listOf("ana@example.com" to true, "  Ana@Example.COM\n" to true, "ana@example.org" to false, "ana.example.com" to false)) {
            val card = SystemContacts.card(
                "1", "Ana", "Ana", "", "", "", listOf(ContactEmail(address, "")), null, setOf(SystemContacts.normalized("ana@example.com")),
            )!!
            assertEquals(address, isMe, card.isMe)
        }
    }

    @Test fun theDemoHasItsOwnCardsAndTheUsersCard() {
        val cards = SampleData.systemContacts(setOf(SampleData.work.email))
        assertEquals(listOf("sample-card-luan"), cards.filter { it.isMe }.map { it.identifier })
        assertEquals(2, cards.count { it.thumbnail != null })
        for (thumbnail in cards.mapNotNull { it.thumbnail }) assertTrue(ContactThumbnail.goesAsItIs(thumbnail))
    }

    @Test fun theSampleOffersTheCardsInSearch() {
        val engine = SampleEngine()
        engine.setSystemContacts(SampleData.systemContacts(setOf(SampleData.work.email)))
        val ana = engine.searchPeople("ana", 4u).first { it.address == SampleData.ana.address }
        assertTrue(ana.saved)
        assertEquals("Northwind Studio", ana.organization)
        val everyone = engine.searchPeople("northwind", 50u).map { it.address }
        assertEquals(everyone.size, everyone.toSet().size)
        // The user's own card is not offered.
        assertTrue(engine.searchPeople("luan", 50u).isEmpty())

        engine.clearSystemContacts()
        assertFalse(engine.searchPeople("ana", 4u).first { it.address == SampleData.ana.address }.saved)
    }

    @Test fun theDemosContactsAreReadOnlyOnceAllowed() = runTest {
        val source = SampleContactSource()
        assertEquals(ContactsAccess.NotDetermined, source.status())
        assertTrue(source.cards(emptySet()).isEmpty())
        assertTrue(source.requestAccess())
        assertEquals(5, source.cards(emptySet()).size)
    }
}
