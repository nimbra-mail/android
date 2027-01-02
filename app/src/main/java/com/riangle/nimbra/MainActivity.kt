package com.riangle.nimbra

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyboardShortcutGroup
import android.view.Menu
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.riangle.nimbra.app.NimbraApp
import com.riangle.nimbra.app.keyboard.LocalMailKeys
import com.riangle.nimbra.app.keyboard.MailKeys
import com.riangle.nimbra.app.keyboard.mailShortcutGroups
import com.riangle.nimbra.background.BackgroundModel
import com.riangle.nimbra.background.NotificationResponder
import com.riangle.nimbra.background.SystemNotifier
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.engine.DeviceContacts
import com.riangle.nimbra.engine.EngineHost
import com.riangle.nimbra.engine.OAuthConfig
import com.riangle.nimbra.engine.SharedEngine
import com.riangle.nimbra.features.mailboxes.EmptyBinDemo
import com.riangle.nimbra.features.notifications.notificationsDemo
import com.riangle.nimbra.features.settings.SettingsPage
import com.riangle.nimbra.model.AddAccountStart
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.Appearance
import com.riangle.nimbra.model.AttachmentFiles
import com.riangle.nimbra.model.ComposeDemo
import com.riangle.nimbra.model.Device
import com.riangle.nimbra.model.HeldDraftStore
import com.riangle.nimbra.model.ImapSetup
import com.riangle.nimbra.model.Phase
import com.riangle.nimbra.model.SampleContactSource
import com.riangle.nimbra.model.SampleData
import com.riangle.nimbra.model.SampleEngine
import com.riangle.nimbra.model.SampleSpaces
import com.riangle.nimbra.model.Upkeep
import com.riangle.nimbra.model.addAccount
import com.riangle.nimbra.model.demoSignedOut
import com.riangle.nimbra.model.enteredBackground
import com.riangle.nimbra.model.enteredForeground
import com.riangle.nimbra.model.finishSignIn
import com.riangle.nimbra.model.isNimbraLink
import com.riangle.nimbra.model.openMailto
import com.riangle.nimbra.model.openMessageLink
import com.riangle.nimbra.model.openNotification
import com.riangle.nimbra.model.openSettings
import com.riangle.nimbra.model.signInPageClosed
import com.riangle.nimbra.model.signInPageFailed
import com.riangle.nimbra.model.signInPageOpened
import com.riangle.nimbra.model.standardPreferences
import com.riangle.nimbra.model.startComposeDemo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The app's one activity. Opens the engine (or, in a debug build launched with
 * `--ez signedIn true`, the sample mail for screenshots), shows [NimbraApp], opens sign-in
 * pages in a Custom Tab and takes their answers back (the redirect's intent filters), or
 * their closing without one. A `mailto:` link from another app opens a new message.
 */
class MainActivity : ComponentActivity() {
    private val demo get() = BuildConfig.DEBUG && intent.getBooleanExtra(DEMO, false)
    private val model: AppModel by viewModels { factory(demo) }
    /** What the layout on screen offers the hardware keyboard (its thread, Search). */
    private val mailKeys = MailKeys()

    /** The system's notification prompt (Android 13 and later), and the answer it waits for. */
    private var permissionAnswer: CompletableDeferred<Boolean>? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        permissionAnswer?.complete(allowed)
        permissionAnswer = null
    }

    /** The system's contacts prompt, once Contacts is turned on in Settings, and the answer it waits for. */
    private var contactsAnswer: CompletableDeferred<Boolean>? = null
    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        contactsAnswer?.complete(allowed)
        contactsAnswer = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val accessibility = getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        model.screenReaderOn = { accessibility?.isTouchExplorationEnabled == true }
        BackgroundModel.inFront(model)
        (model.upkeep.notifier as? SystemNotifier)?.prompt = ::askToNotify
        (model.device.contacts as? DeviceContacts)?.prompt = ::askForContacts
        model.start()
        lifecycleScope.launch {
            model.pages.collect { url -> openSignInPage(Uri.parse(url)) }
        }
        if (savedInstanceState == null) {
            intent?.let(::take)
            presentAtLaunch()?.let { model.addAccount(it) }
            presentSettingsAtLaunch()
            showSignedOutDemo()
            NotificationResponder.opened(intent)?.let { model.openNotification(it.id, it.subject) }
            if (demo) model.notificationsDemo(intent.getStringExtra(PRESENT))
            composeAtLaunch()
        }
        setContent {
            val appearance by model.state.map { it.appearance }.collectAsStateWithLifecycle(model.state.value.appearance)
            val themeColors by model.state.map { it.themeColors }.collectAsStateWithLifecycle(model.state.value.themeColors)
            val dark = when (appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            // The system bars' icons follow the app's appearance, not only the system's.
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            NimbraTheme(dark = dark, theme = themeColors) {
                CompositionLocalProvider(LocalMailKeys provides mailKeys) { NimbraApp(model) }
            }
        }
    }

    /** The hardware keyboard's shortcuts in the Keyboard Shortcuts Helper (Meta + /), by iOS's menus. */
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        val state = model.state.value
        if (state.phase == Phase.SignedIn) data += mailShortcutGroups(this, state, mailKeys)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
        NotificationResponder.opened(intent)?.let { model.openNotification(it.id, it.subject) }
    }

    /**
     * A link the app was opened with: a `mailto:` link writes a new message once an account is
     * there to write from; a `nimbra:` link opens the email it names; anything else is a sign-in page's answer.
     */
    private fun take(intent: Intent) {
        val data = intent.data ?: return
        if (data.scheme.equals("mailto", ignoreCase = true)) {
            val link = data.toString()
            lifecycleScope.launch {
                model.state.first { it.phase != Phase.Starting }
                model.openMailto(link)
            }
        } else if (isNimbraLink(data.toString())) {
            model.openMessageLink(data.toString())
        } else {
            model.finishSignIn(data.toString())
        }
    }

    /** Back in front: what the outbox said while Nimbra was away. */
    override fun onStart() {
        super.onStart()
        model.enteredForeground()
    }

    /** Leaving the front: the badge, what waits written, and the next background refresh asked for. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.enteredBackground()
    }

    override fun onDestroy() {
        if (isFinishing) BackgroundModel.inFront(null)
        (model.upkeep.notifier as? SystemNotifier)?.let { if (it.prompt == ::askToNotify) it.prompt = null }
        (model.device.contacts as? DeviceContacts)?.let { if (it.prompt == ::askForContacts) it.prompt = null }
        permissionAnswer?.complete(false)
        contactsAnswer?.complete(false)
        super.onDestroy()
    }

    /** The system's prompt to notify, after 16 · Ask. Whether it was allowed. */
    private suspend fun askToNotify(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        permissionAnswer?.complete(false)
        val answer = CompletableDeferred<Boolean>()
        permissionAnswer = answer
        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        return answer.await()
    }

    /** The system's prompt to read the contacts, after Contacts was turned on. Whether it was allowed. */
    private suspend fun askForContacts(): Boolean {
        contactsAnswer?.complete(false)
        val answer = CompletableDeferred<Boolean>()
        contactsAnswer = answer
        contactsPermission.launch(Manifest.permission.READ_CONTACTS)
        return answer.await()
    }

    /**
     * Debug builds on the sample mail open Settings straight away, for screenshots:
     * `--es present settings`, and a page of it with `--es settings appearance` (see
     * [SettingsPage.atLaunch]).
     */
    private fun presentSettingsAtLaunch() {
        if (!demo || intent.getStringExtra(PRESENT) != "settings") return
        val page = intent.getStringExtra(SETTINGS)
        SettingsPage.pending = SettingsPage.atLaunch(page, SampleData.work.id, SampleData.personal.id)
        // `--es settingsAt bottom`: Settings starts at its end (Backup); `--ez backupReview true`: a sample backup's review.
        SettingsPage.startsAtBottom = intent.getStringExtra(SETTINGS_AT) == "bottom"
        SettingsPage.showsBackupReview = intent.getBooleanExtra(BACKUP_REVIEW, false)
        model.openSettings()
        // `signed-out`: the account with its own servers, its password refused.
        if (page == "signed-out") {
            lifecycleScope.launch {
                // Once the launch's refresh has reached the account, which would clear it.
                model.state.first { it.inboxListing?.isFresh == true }
                kotlinx.coroutines.delay(500)
                model.handle(com.riangle.nimbra.engine.MailError.SignedOut(SampleData.personal.id), SampleData.personal.id, report = false)
            }
        }
    }

    /** The sample accounts `--es signedOut` has the server refuse. */
    private fun signedOutDemo(): Set<String> = when (intent.getStringExtra(SIGNED_OUT)) {
        "all" -> SampleData.spaced.map { it.id }.toSet()
        "first", "one" -> setOf(SampleData.personal.id)
        else -> emptySet()
    }

    /** `--es signedOut`: the app knows from the start, and with `first` the Inbox's list is up. */
    private fun showSignedOutDemo() {
        val ids = if (demo) signedOutDemo() else emptySet()
        if (ids.isEmpty()) return
        lifecycleScope.launch {
            model.state.first { it.phase == Phase.SignedIn }
            model.demoSignedOut(ids, reconnecting = intent.getStringExtra(SIGNED_OUT) == "first")
        }
    }

    /** Back in front: a sign-in page that sent no answer (onNewIntent comes first) was closed. */
    override fun onResume() {
        super.onResume()
        model.signInPageClosed()
    }

    /** Only the providers' own https pages, in a Custom Tab (the browser's, not a web view). */
    private fun openSignInPage(page: Uri) {
        if (page.scheme != "https") {
            model.signInPageFailed()
            return
        }
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, page)
            model.signInPageOpened()
        } catch (_: ActivityNotFoundException) {
            model.signInPageFailed()
        }
    }

    /**
     * Debug builds open a sheet straight away, for screenshots: `--es present add-account`
     * (09 · Add account), `--es present other-address` (10 · IMAP setup) or `--es present gmail`
     * (the Gmail form, with an app password); the notifications' are `notificationsDemo`'s.
     */
    private fun presentAtLaunch(): AddAccountStart? {
        if (!BuildConfig.DEBUG) return null
        // `--es imapDemo certificate`: servers whose certificate is for another name, and the offer to use it;
        // `--es imapDemo signing-in`: the page shown while it signs in.
        ImapSetup.demoLaunch = intent.getStringExtra(IMAP_DEMO)
        // `--ez emptyBin true`: the first Trash or Spam opened asks to be emptied.
        EmptyBinDemo.launch = demo && intent.getBooleanExtra(EMPTY_BIN, false)
        return when (intent.getStringExtra(PRESENT)) {
            "add-account" -> AddAccountStart.Providers
            "other-address" -> AddAccountStart.OtherAddress
            "gmail" -> AddAccountStart.Gmail
            else -> null
        }
    }

    /**
     * Debug builds open the composer or a toast straight away, for screenshots of the 04, 13 and
     * 14 frames: `--es compose new|reply|attachments|suggestions|from|from-alias|send-later|draft-gone`,
     * `--es toast undo|offline` (`--ez offline true`: the sample engine is offline).
     */
    private fun composeAtLaunch() {
        if (!BuildConfig.DEBUG) return
        ComposeDemo.launch = ComposeDemo.named(intent.getStringExtra(COMPOSE))
        val toast = intent.getStringExtra(TOAST)
        if (ComposeDemo.launch == null && toast == null) return
        lifecycleScope.launch {
            model.state.first { it.phase == Phase.SignedIn }
            model.startComposeDemo(toast)
        }
    }

    private fun factory(demo: Boolean): ViewModelProvider.Factory {
        val context = applicationContext
        // `--es present inbox-zero`: the sample with nothing in the inbox (07 · Inbox zero).
        val zero = demo && intent.getStringExtra(PRESENT) == "inbox-zero"
        return viewModelFactory {
            initializer {
                AppModel(
                    open = {
                        if (demo) {
                            val offline = intent.getBooleanExtra(OFFLINE, false)
                            // `--es signedOut all` (nothing kept), `first` (one of them just signed in to) or
                            // `one` (the others' mail is there): `showSignedOutDemo`.
                            val signedOut = signedOutDemo()
                            val firstSync = intent.getBooleanExtra(FIRST_SYNC, false) || intent.getStringExtra(SIGNED_OUT) == "all"
                            // `--es readerImages off` (none in reader mode), `--ez badgeAllFolders true`
                            // (the badge counts all folders), `--es draftState sent` (a draft gone was sent elsewhere),
                            // `--ez groupBySender true` (mail grouped by sender).
                            val preferences = standardPreferences.copy(
                                readerImages = intent.getStringExtra(READER_IMAGES) != "off",
                                badgeAllFolders = intent.getBooleanExtra(BADGE_ALL_FOLDERS, false),
                                groupBySender = intent.getBooleanExtra(GROUP_BY_SENDER, false),
                            )
                            val sentElsewhere = intent.getStringExtra(DRAFT_STATE) == "sent"
                            // `--ez sampleSpaces true`: three Spaces, Work shown (desktop's `NIMBRA_SPACES`).
                            // With a third account, press@, for Side project (iOS: `SampleData.spaced`).
                            val spaced = intent.getBooleanExtra(SAMPLE_SPACES, false)
                            val accounts = if (spaced) SampleData.spaced else SampleData.accounts
                            val spaces = if (spaced) {
                                SampleSpaces.sample(
                                    work = context.getString(R.string.spaces_sample_work),
                                    personal = context.getString(R.string.spaces_first_name),
                                    side = context.getString(R.string.spaces_sample_side),
                                    workAccount = SampleData.work.id,
                                    personalAccount = SampleData.personal.id,
                                    sideAccount = SampleData.press.id,
                                )
                            } else {
                                SampleSpaces()
                            }
                            EngineHost(
                                if (zero) {
                                    SampleEngine(items = emptyList(), accounts = accounts, offline = offline, preferences = preferences, draftsSentElsewhere = sentElsewhere, spaceKeeper = spaces)
                                } else {
                                    SampleEngine(accounts = accounts, offline = offline, firstSync = firstSync, signedOut = signedOut, preferences = preferences, draftsSentElsewhere = sentElsewhere, spaceKeeper = spaces)
                                },
                                OAuthConfig.bundled,
                                functions = SampleEngine.functions,
                            )
                        } else {
                            SharedEngine.host(context)
                        }
                    },
                    files = AttachmentFiles(java.io.File(context.cacheDir, "attachments"), context.getString(R.string.attachment)),
                    upkeep = Upkeep.live(context, demo),
                    device = if (demo) {
                        // `--es contacts on|denied|failed`: the demo's Contacts as Settings shows it.
                        Device.live(context, demo = true).let { live ->
                            // `--ez firstSync true`: no inbox was ever listed on this phone.
                            if (intent.getBooleanExtra(FIRST_SYNC, false) || intent.getStringExtra(SIGNED_OUT) == "all") {
                                SampleData.accounts.forEach { live.settings.setLoadedOnce(it.id, false) }
                            }
                            val contacts = SampleContactSource.Demo.of(intent.getStringExtra(CONTACTS))
                            if (contacts != SampleContactSource.Demo.Off) live.settings.contactsOn = contacts.isOn
                            Device(live.settings, SampleContactSource(contacts), live.images)
                        }
                    } else {
                        Device.live(context)
                    },
                    heldDraftStore = if (demo) null else HeldDraftStore.live(context),
                )
            }
        }
    }

    private companion object {
        /** `adb shell am start -n com.riangle.nimbra/.MainActivity --ez signedIn true` */
        const val DEMO = "signedIn"

        /** `--es present add-account`, `other-address`, `notifications-ask`, `notify`, `inbox-zero` or `settings` (debug builds). */
        const val PRESENT = "present"

        /** `--es compose new|reply|…` (debug builds). */
        const val COMPOSE = "compose"

        /** `--es toast undo|offline` (debug builds). */
        const val TOAST = "toast"

        /** `--ez offline true`: the sample engine is offline (debug builds). */
        const val OFFLINE = "offline"

        /** `--ez firstSync true`: the sample inboxes start with nothing kept, and their first listing takes 8 s (debug builds). */
        const val FIRST_SYNC = "firstSync"

        /** `--es signedOut all|first|one`: sample accounts the server refuses, the last two with the mail kept (debug builds). */
        const val SIGNED_OUT = "signedOut"

        /** `--es settings appearance`: the page of Settings `present settings` opens on. */
        const val SETTINGS = "settings"

        /** `--es contacts on|denied|failed`: the demo's Contacts. */
        const val CONTACTS = "contacts"

        /**
         * `--es imapDemo certificate` (with `--es present other-address`): the certificate name
         * offer; `--es imapDemo signing-in`: the page shown while it signs in.
         */
        const val IMAP_DEMO = "imapDemo"

        /** `--ez emptyBin true`: the first Trash or Spam opened asks to be emptied. */
        const val EMPTY_BIN = "emptyBin"

        /** `--es readerImages off`: Show images in reader mode starts off. */
        const val READER_IMAGES = "readerImages"

        /** `--ez badgeAllFolders true`: Badge counts starts on All folders. */
        const val BADGE_ALL_FOLDERS = "badgeAllFolders"
        const val GROUP_BY_SENDER = "groupBySender"

        /** `--es draftState sent` (with `--es compose draft-gone`): the draft was sent elsewhere, not deleted. */
        const val DRAFT_STATE = "draftState"

        /** `--es settingsAt bottom`: Settings starts scrolled to its end, for Backup. */
        const val SETTINGS_AT = "settingsAt"

        /** `--ez backupReview true`: Settings › Backup shows a sample backup's review. */
        const val BACKUP_REVIEW = "backupReview"

        /** `--ez sampleSpaces true`: the sample mail in three Spaces, Work shown (debug builds). */
        const val SAMPLE_SPACES = "sampleSpaces"
    }
}
