package com.riangle.nimbra.model

import com.riangle.nimbra.background.NotificationButton
import com.riangle.nimbra.background.NotificationSound
import com.riangle.nimbra.background.NotificationStore
import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.design.ThemeColors
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.model.FakeEngine.Companion.gmail
import com.riangle.nimbra.model.FakeEngine.Companion.imap
import java.io.ByteArrayInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Settings › Backup carries the settings this phone keeps itself under `app.android`
 * ([PhoneSettings]): exported with the engine's backup, imported after it, each value checked.
 */
class PhoneSettingsBackupTest {
    /** What the engine's backup looks like around `app`: a Mac's part is already in it. */
    private val engineBackup = """{"format":1,"preferences":{"checkIntervalSeconds":60},"app":{"macos":{"swipes":{"right":"trash"}}}}"""

    private class Phone(val engine: LookEngine, val model: AppModel, val settings: DeviceSettings, val store: NotificationStore, val contacts: FakeContactSource)

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun phone(scope: TestScope, access: ContactsAccess = ContactsAccess.Authorized): Phone {
        val engine = LookEngine.of(gmail, imap)
        engine.backup = engineBackup.encodeToByteArray()
        engine.backupReview = BackupReview(listOf(gmail.email, imap.email), emptyList(), emptyList())
        val settings = DeviceSettings()
        val store = NotificationStore()
        val contacts = FakeContactSource(access)
        val model = AppModel(
            open = { EngineHost(engine, OAuthConfig.make("", "", "x"), Dispatchers.Unconfined, functions = AreaEngine.functions) },
            scope = TestScope(UnconfinedTestDispatcher(scope.testScheduler)),
            upkeep = Upkeep(FakeNotifier(), store, FakeScheduler(), now = { 1_800_000_000_000 }, sleep = {}),
            device = Device(settings, contacts, FakeImages()),
        ).also { it.start() }
        return Phone(engine, model, settings, store, contacts)
    }

    /** Every setting moved away from where a new install starts. */
    private fun AppModel.changeEverything() {
        setAppearance(Appearance.Dark)
        setThemeColors(ThemeColors.Nord)
        setSwipes(Swipes(right = SwipeChoice.Star, left = SwipeChoice.Read, leftFull = SwipeChoice.None))
        setInboxType(InboxType.StarredFirst)
        setZeroLook(ZeroLook.Classic)
        setAccountColors(true)
        setAfterHandling(AfterHandling.Next)
        setUsageCounts(false)
        setSystemContactsOn(true)
        setNotificationButton(NotificationButton.Done, false)
        setNotificationButton(NotificationButton.Trash, true)
        setNotificationSound(NotificationSound.Chord)
        setNotifies(false, imap.id)
    }

    private suspend fun AppModel.import(bytes: ByteArray): BackupReview? {
        val pending = reviewSettingsBackup("Nimbra Settings.json") { ByteArrayInputStream(bytes) } ?: return null
        return importSettingsBackup(pending)
    }

    private fun backupWith(android: String?) = """{"format":1,"app":{"macos":{"swipes":{"right":"trash"}}${android?.let { ""","android":$it""" }.orEmpty()}}}""".encodeToByteArray()

    @Test fun exportAddsThePhonesSettingsUnderAppAndroidAndKeepsTheRest() = runTest {
        val from = phone(this)
        from.model.changeEverything()
        val backup = Json.parseToJsonElement(from.model.makeSettingsBackup()!!.bytes.decodeToString()).jsonObject

        assertEquals(setOf("format", "preferences", "app"), backup.keys)
        assertEquals(Json.parseToJsonElement("""{"checkIntervalSeconds":60}"""), backup["preferences"])
        val app = backup["app"]!!.jsonObject
        assertEquals(Json.parseToJsonElement("""{"swipes":{"right":"trash"}}"""), app["macos"])
        assertEquals(
            Json.parseToJsonElement(
                """{"appearance":"Dark","themeColors":"nord","inboxType":"starred-first","inboxZero":"classic","accountColors":true,
                "swipes":{"right":"star","left":"read","leftFull":"none"},"contacts":true,"usageCounts":false,
                "notificationButtons":["read","trash"],"notificationSound":"chord","afterHandling":"next"}""",
            ),
            app["android"],
        )
    }

    @Test fun exportThenImportBringsBackEverySetting() = runTest {
        val from = phone(this)
        from.model.changeEverything()
        val bytes = from.model.makeSettingsBackup()!!.bytes

        val to = phone(this, access = ContactsAccess.NotDetermined)
        assertNotNull(to.model.import(bytes))
        assertEquals(from.model.phoneSettings(), to.model.phoneSettings())

        // Kept, and what the screens show follows at once.
        val state = to.model.state.value
        assertEquals(Appearance.Dark, state.appearance)
        assertEquals(ThemeColors.Nord, state.themeColors)
        assertEquals(Swipes(SwipeChoice.Star, SwipeChoice.Read, SwipeChoice.None), state.swipes)
        assertEquals(InboxType.StarredFirst, state.inboxType)
        assertEquals(ZeroLook.Classic, state.zeroLook)
        assertTrue(state.accountColors)
        assertEquals(AfterHandling.Next, state.afterHandling)
        assertEquals(AfterHandling.Next, to.settings.afterHandling)
        assertFalse(state.settings.usageCounts)
        assertFalse(to.settings.usageCounts)
        assertEquals(listOf(NotificationButton.MarkRead, NotificationButton.Trash), state.notifications.buttons)
        assertEquals(NotificationSound.Chord, state.notifications.sound)
        assertEquals(NotificationSound.Chord, to.store.sound)
        // Contacts goes through its switch: Android was asked, once.
        assertEquals(1, to.contacts.requests)
        assertTrue(to.settings.contactsOn)
        assertTrue(state.contacts.isOn)
    }

    @Test fun contactsRefusedStayOff() = runTest {
        val from = phone(this)
        from.model.setSystemContactsOn(true)
        val to = phone(this, access = ContactsAccess.Denied)
        to.model.import(from.model.makeSettingsBackup()!!.bytes)
        assertFalse(to.settings.contactsOn)
    }

    @Test fun unknownOrWrongValuesLeaveTheSettingsAsTheyAre() = runTest {
        val to = phone(this)
        to.model.changeEverything()
        val before = to.model.phoneSettings()
        to.model.import(
            backupWith(
                """{"appearance":"Purple","themeColors":7,"inboxType":null,"inboxZero":["classic"],"accountColors":"false",
                "swipes":{"right":"fling","left":true},"contacts":0,"usageCounts":"yes",
                "notificationButtons":["done","explode"],"notificationSound":"siren","afterHandling":"explode","notifies":{"ana@example.org":"on","nobody@example.com":true}}""",
            ),
        )
        assertEquals(before, to.model.phoneSettings())

        // Wrong shapes for whole parts too.
        to.model.import(backupWith("""{"swipes":"done","notificationButtons":"done","notifies":[true]}"""))
        assertEquals(before, to.model.phoneSettings())
        to.model.import(backupWith("\"android\""))
        assertEquals(before, to.model.phoneSettings())
    }

    @Test fun eachValidValueIsTakenOnItsOwn() = runTest {
        val to = phone(this)
        to.model.import(backupWith("""{"appearance":"Purple","themeColors":"one","swipes":{"right":"fling","leftFull":"done"},"notifies":{"ANA@gmail.com":false}}"""))
        val now = to.model.phoneSettings()
        assertEquals(Appearance.System, now.appearance)
        assertEquals(ThemeColors.One, now.themeColors)
        assertEquals(Swipes(SwipeChoice.Done, SwipeChoice.Snooze, SwipeChoice.Done), now.swipes)
        // An earlier version's mutes, which the engine keeps now.
        assertFalse(to.model.state.value.notifies(gmail.id))
        assertTrue(to.model.state.value.notifies(imap.id))
        assertEquals(ThemeColors.One, to.model.state.value.themeColors)
    }

    @Test fun aBackupWithoutAppAndroidChangesNothingOnThePhone() = runTest {
        val to = phone(this)
        to.model.changeEverything()
        val before = to.model.phoneSettings()
        // A Mac's or an iPhone's: other apps' parts, never read.
        assertNotNull(to.model.import(backupWith(null)))
        assertEquals(before, to.model.phoneSettings())
        to.model.import("""{"format":1}""".encodeToByteArray())
        assertEquals(before, to.model.phoneSettings())
        to.model.import("""{"format":1,"app":{"ios":{"appearance":"Light"}}}""".encodeToByteArray())
        assertEquals(before, to.model.phoneSettings())
    }

    @Test fun readsOnlyItsOwnPart() {
        assertNull(phoneSettingsIn("not json".encodeToByteArray()))
        assertNull(phoneSettingsIn("[1]".encodeToByteArray()))
        assertNull(phoneSettingsIn("""{"app":[]}""".encodeToByteArray()))
        assertEquals(JsonObject(emptyMap()), phoneSettingsIn("""{"app":{"android":{}}}""".encodeToByteArray()))
    }

    @Test fun encodingRoundTrips() {
        val settings = PhoneSettings(
            Appearance.Light, ThemeColors.Meridian, Swipes(SwipeChoice.Trash, SwipeChoice.Done, SwipeChoice.Snooze), InboxType.StarredFirst,
            ZeroLook.Classic, accountColors = true, contacts = true, usageCounts = false,
            notificationButtons = listOf(NotificationButton.Trash), afterHandling = AfterHandling.Next,
        )
        val defaults = PhoneSettings(
            Appearance.System, ThemeColors.Nimbra, Swipes.standard, InboxType.Standard, ZeroLook.SunAndMoon,
            accountColors = false, contacts = false, usageCounts = true,
            notificationButtons = NotificationButton.standard,
        )
        assertEquals(settings, defaults.updated(settings.encoded()))
        assertEquals(defaults, defaults.updated(JsonObject(emptyMap())))
        // Engine bytes that are not a JSON object go out as they came.
        val odd = "not json".encodeToByteArray()
        assertTrue(odd.contentEquals(withPhoneSettings(odd, settings)))
    }
}
