package com.riangle.nimbra.model

import com.riangle.nimbra.core.MarkReadChoice
import com.riangle.nimbra.core.NimbraException
import com.riangle.nimbra.core.ScheduledSend
import com.riangle.nimbra.core.SnoozedThread
import com.riangle.nimbra.core.TextSize
import com.riangle.nimbra.design.NimbraColors
import com.riangle.nimbra.design.ThemeColors
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings: preferences through the engine, the choices, removing an account, Add account, and what the phone keeps (iOS: SettingsTests). */
class SettingsTest {
    private val gmail = FakeEngine.gmail
    private val imap = FakeEngine.imap

    // Preferences

    @Test fun preferencesRoundTripThroughTheEngine() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.prefs = engine.prefs.copy(checkEverySeconds = 300u)
        val app = settingsModel(engine, this)
        app.start()
        app.loadPreferences()
        assertEquals(300u, app.state.value.preferences?.checkEverySeconds)

        app.updatePreference { it.copy(undoSendSeconds = UndoSendDelay.Twenty.seconds) }
        app.updatePreference { it.copy(markRead = MarkReadChoice.NEVER) }
        app.updatePreference { it.copy(loadImages = false) }

        val kept = engine.prefs
        assertEquals(20u, kept.undoSendSeconds)
        assertEquals(MarkReadChoice.NEVER, kept.markRead)
        assertFalse(kept.loadImages)
        assertEquals(300u, kept.checkEverySeconds)
        assertEquals(kept, app.state.value.preferences)
        // Reading follows what was kept.
        assertFalse(app.state.value.readingOptions.loadImages)
    }

    @Test fun notifyAboutPicksTheInboxOrAllFoldersAndIsKeptByTheEngine() = runTest {
        assertEquals(FoldersChoice.Inbox, FoldersChoice.of(false))
        assertEquals(FoldersChoice.AllFolders, FoldersChoice.of(true))
        assertEquals(listOf(false, true), FoldersChoice.entries.map { it.allFolders })

        val engine = FakeEngine(listOf(gmail))
        val app = settingsModel(engine, this)
        app.start()
        app.loadPreferences()
        assertFalse(app.state.value.preferences!!.notifyAllFolders)
        app.updatePreference { it.copy(notifyAllFolders = FoldersChoice.AllFolders.allFolders) }
        assertTrue(engine.prefs.notifyAllFolders)
        assertEquals(FoldersChoice.AllFolders, FoldersChoice.of(app.state.value.preferences!!.notifyAllFolders))
        app.updatePreference { it.copy(notifyAllFolders = FoldersChoice.Inbox.allFolders) }
        assertFalse(engine.prefs.notifyAllFolders)
    }

    @Test fun aRefusedPreferenceIsPutBackAndSaysWhy() = runTest {
        val engine = FakeEngine(listOf(gmail))
        val app = settingsModel(engine, this)
        app.start()
        app.loadPreferences()
        engine.fail("setPreferences", NimbraException.Failed("Disk full"))
        app.updatePreference { it.copy(badge = false) }
        assertTrue(app.state.value.preferences!!.badge)
        assertNotNull(app.state.value.alert)
    }

    @Test fun anUnchangedPreferenceIsNotWritten() = runTest {
        val engine = FakeEngine(listOf(gmail))
        val app = settingsModel(engine, this)
        app.start()
        app.loadPreferences()
        app.updatePreference { it.copy(badge = it.badge) }
        assertFalse("setPreferences" in engine.calls)
    }

    @Test fun aKeptTextSizeChangesHowMailIsDrawn() = runTest {
        val engine = FakeEngine(listOf(gmail))
        val app = settingsModel(engine, this)
        app.start()
        app.updatePreference { it.copy(textSize = TextSize.LARGE) }
        assertEquals(17f / 15f, app.state.value.readingOptions.textScale, 0.0001f)
    }

    @Test fun aKeptPreferenceTellsTheBadge() = runTest {
        val engine = NotifyEngine(FakeEngine(listOf(gmail))).apply { badge = 7u }
        val notifier = FakeNotifier().apply { status = com.riangle.nimbra.background.NotificationPermission.Allowed }
        val app = settingsModel(engine, this, notifier = notifier)
        app.start()
        app.loadNotificationSettings()
        notifier.badge = null
        app.updatePreference { it.copy(notificationSound = false) }
        assertEquals(7, notifier.badge)
    }

    @Test fun choicesReadStoredSecondsAsTheMacDoes() {
        assertEquals(CheckInterval.TenSeconds, CheckInterval.of(15u))
        assertEquals(CheckInterval.ThirtySeconds, CheckInterval.of(30u))
        assertEquals(CheckInterval.OneMinute, CheckInterval.of(90u))
        assertEquals(CheckInterval.FiveMinutes, CheckInterval.of(600u))
        assertEquals(UndoSendDelay.Five, UndoSendDelay.of(6u))
        assertEquals(UndoSendDelay.Five, UndoSendDelay.of(5u))
        assertEquals(UndoSendDelay.Off, UndoSendDelay.of(0u))
        assertEquals(UndoSendDelay.Ten, UndoSendDelay.of(11u))
    }

    // Always load images from (iOS: ImagesFromTests)

    @Test fun removingAnEntryKeepsTheOthers() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.prefs = engine.prefs.copy(loadImages = false, imagesFrom = listOf("a@example.org", "example.com", "b.example"))
        val app = settingsModel(engine, this)
        app.start()
        app.loadReadingOptions()
        app.removeImagesFrom(listOf("example.com"))
        assertEquals(listOf("a@example.org", "b.example"), engine.prefs.imagesFrom)
        assertEquals(listOf("a@example.org", "b.example"), app.state.value.preferences?.imagesFrom)
        assertEquals(listOf("a@example.org", "b.example"), app.state.value.readingOptions.imagesFrom)
    }

    @Test fun aRefusedRemovalIsPutBack() = runTest {
        val engine = FakeEngine(listOf(gmail))
        engine.prefs = engine.prefs.copy(imagesFrom = listOf("example.com"))
        val app = settingsModel(engine, this)
        app.start()
        app.loadReadingOptions()
        engine.fail("setPreferences", NimbraException.Failed("Disk full"))
        app.removeImagesFrom(listOf("example.com"))
        assertEquals(listOf("example.com"), app.state.value.preferences?.imagesFrom)
        assertEquals(listOf("example.com"), app.state.value.readingOptions.imagesFrom)
        assertNotNull(app.state.value.alert)
    }

    // Accounts

    @Test fun removingAnAccountKeepsSettingsUpUntilTheLast() = runTest {
        val engine = FakeEngine(listOf(gmail, imap))
        val app = settingsModel(engine, this)
        app.start()
        app.openSettings()

        assertTrue(app.removeAccountInSettings("i1"))
        assertEquals(listOf("g1"), app.state.value.accounts.map { it.id })
        assertTrue(app.state.value.showsSettings)
        assertEquals(Phase.SignedIn, app.state.value.phase)

        assertTrue(app.removeAccountInSettings("g1"))
        assertTrue(app.state.value.accounts.isEmpty())
        assertFalse(app.state.value.showsSettings)
        assertEquals(Phase.Welcome, app.state.value.phase)
        assertTrue("remove g1" in engine.calls)
    }

    @Test fun aRefusedRemovalKeepsTheAccount() = runTest {
        val engine = FakeEngine(listOf(gmail))
        val app = settingsModel(engine, this)
        app.start()
        app.openSettings()
        engine.fail("removeAccount", NimbraException.Failed("Keychain"))
        assertFalse(app.removeAccountInSettings("g1"))
        assertEquals(listOf("g1"), app.state.value.accounts.map { it.id })
        assertTrue(app.state.value.showsSettings)
        assertNotNull(app.state.value.alert)
    }

    @Test fun addAccountOpensOnceSettingsHasClosed() = runTest {
        val app = settingsModel(FakeEngine(), this)
        app.openSettings()
        app.addAccountFromSettings()
        assertFalse(app.state.value.showsSettings)
        assertNull(app.state.value.addingAccount)
        app.settingsClosed()
        assertEquals(AddAccountStart.Providers, app.state.value.addingAccount)
        app.closeAddAccount()
        app.settingsClosed()
        assertNull(app.state.value.addingAccount)
    }

    @Test fun settingsGoingAwayWhileUpOpensNothing() = runTest {
        // The activity made again (a rotation) takes the sheet down and up again: Settings stays.
        val app = settingsModel(FakeEngine(), this)
        app.openSettings()
        app.settingsClosed()
        assertTrue(app.state.value.showsSettings)
        assertNull(app.state.value.addingAccount)
    }

    // Kept on this phone

    @Test fun theThemeItsColorsAndUsageCountsAreKeptOnThePhone() = runTest {
        val settings = DeviceSettings()
        val app = settingsModel(FakeEngine(), this, settings = settings)
        assertEquals(Appearance.System, app.state.value.appearance)
        assertEquals(ThemeColors.Nimbra, app.state.value.themeColors)
        assertTrue(app.state.value.settings.usageCounts)

        app.setAppearance(Appearance.Dark)
        app.setThemeColors(ThemeColors.Nord)
        app.setUsageCounts(false)

        val again = settingsModel(FakeEngine(), this, settings = settings)
        assertEquals(Appearance.Dark, again.state.value.appearance)
        assertEquals(ThemeColors.Nord, again.state.value.themeColors)
        assertFalse(again.state.value.settings.usageCounts)
    }

    @Test fun aThemeKeyThisVersionDoesNotKnowIsNimbra() {
        assertEquals(ThemeColors.Nimbra, ThemeColors.of(null))
        assertEquals(ThemeColors.Nimbra, ThemeColors.of("solarized"))
        assertEquals(ThemeColors.JetBrains, ThemeColors.of("jetbrains"))
    }

    // Theme colors (iOS: ThemeColors.swift)

    @Test fun nimbraIsTheFigmaVariablesAndAnotherThemeFollowsItsValues() {
        assertEquals(NimbraColors.Dark, NimbraColors.of(ThemeColors.Nimbra, dark = true))
        assertEquals(NimbraColors.Light, NimbraColors.of(ThemeColors.Nimbra, dark = false))

        val nord = NimbraColors.of(ThemeColors.Nord, dark = true)
        assertEquals(0xFF88C0D0.toInt(), nord.accent.toArgbInt())
        assertEquals(0xFF2E3440.toInt(), nord.bgList.toArgbInt())
        assertEquals(0xFF3B4252.toInt(), nord.surfaceRaised.toArgbInt())
        // The selection is the accent at 13% in dark, 9% in light, as the Mac selects.
        assertEquals(0.13f, nord.surfaceSelected.alpha, 0.01f)
        assertEquals(0.09f, NimbraColors.of(ThemeColors.Nord, dark = false).surfaceSelected.alpha, 0.01f)
        // The primary fill: the theme's two ends, the step between halfway.
        assertEquals(0xFF5E81AC.toInt(), nord.brandViolet.toArgbInt())
        assertEquals(0xFF81A1C1.toInt(), nord.brandRose.toArgbInt())
        assertEquals(0xFF6F91B6.toInt(), nord.brandOrchid.toArgbInt())
        // Borders, glass and the scrim are the same in every theme.
        assertEquals(NimbraColors.Dark.borderSubtle, nord.borderSubtle)
        assertEquals(NimbraColors.Dark.scrim, nord.scrim)
    }

    @Test fun monoTintsEveryLabelWithSecondaryText() {
        val mono = NimbraColors.of(ThemeColors.Mono, dark = false)
        assertTrue(mono.labelTints.all { it == mono.textSecondary })
        val nimbra = NimbraColors.Light
        assertEquals(listOf(nimbra.accent, nimbra.accentAmber, nimbra.accentRose, nimbra.accentSky, nimbra.accentMint), nimbra.labelTints)
    }

    // Privacy

    @Test fun clearingKeptMailEmptiesWhatTheAppShowsAndKeepsWhatWaits() = runTest {
        val engine = SettingsEngine(FakeEngine(listOf(FakeEngine.imap)))
        engine.base.cached[ListingKey("i1", com.riangle.nimbra.core.Mailbox.Inbox)] = listOf(FakeEngine.row("a"))
        val app = settingsModel(engine, this)
        app.start()
        val snoozes = listOf(SnoozedThread("s1", "i1", 1, true, "Lunch", "Ana", ""))
        val scheduled = listOf(ScheduledSend("d1", 2, "Offer"))
        app._state.value = app.state.value.copy(
            blockedSenders = mapOf("i1" to listOf("spam@example.com")),
            waitingMessages = mapOf("i1" to 2),
            queuedChanges = mapOf("i1" to 3),
            snoozes = mapOf("i1" to snoozes),
            scheduledSends = mapOf("i1" to scheduled),
        )
        app.contactsLearnt += "i1"
        app.clearKeptMailNow()
        assertTrue("clearKeptMail" in engine.base.calls)
        val state = app.state.value
        assertTrue(state.blockedSenders.isEmpty())
        // What no server has stays in the engine, and here.
        assertEquals(mapOf("i1" to 2), state.waitingMessages)
        assertEquals(mapOf("i1" to 3), state.queuedChanges)
        assertEquals(mapOf("i1" to snoozes), state.snoozes)
        assertEquals(mapOf("i1" to scheduled), state.scheduledSends)
        assertTrue(app.contactsLearnt.isEmpty())
        assertFalse(state.settings.isClearingKeptMail)
        // The inbox was listed again from the server.
        assertTrue(engine.base.calls.any { it.startsWith("refresh") })
    }

    private fun androidx.compose.ui.graphics.Color.toArgbInt(): Int {
        fun channel(value: Float) = (value * 255 + 0.5f).toInt()
        return (channel(alpha) shl 24) or (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
    }
}
