package com.riangle.nimbra.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.riangle.nimbra.app.regular.ComposeSheet
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.Space
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.color
import com.riangle.nimbra.features.blocking.BlockedSendersScreen
import com.riangle.nimbra.features.filters.FilterFormScreen
import com.riangle.nimbra.features.filters.FiltersScreen
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.Appearance
import com.riangle.nimbra.model.SampleSecurity
import com.riangle.nimbra.model.SettingsOpening
import com.riangle.nimbra.model.closeSettings
import com.riangle.nimbra.model.loadFilters
import com.riangle.nimbra.model.loadKeyBook
import com.riangle.nimbra.model.settingsClosed
import com.riangle.nimbra.model.showBlocked
import com.riangle.nimbra.model.signIn
import com.riangle.nimbra.model.unblockAddress
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The pages Settings pushes (iOS: SettingsRoute), as type-safe routes. */
sealed interface SettingsPage {
    @Serializable data object Home : SettingsPage
    @Serializable data class Account(val id: String) : SettingsPage
    /** A signature of the account, or a new one (null). */
    @Serializable data class Signature(val accountId: String, val id: String? = null) : SettingsPage
    /** The addresses the account sends from (Send as), adding one, and one of them. */
    @Serializable data class Addresses(val accountId: String) : SettingsPage
    @Serializable data class NewAddress(val accountId: String) : SettingsPage
    @Serializable data class Address(val accountId: String, val address: String) : SettingsPage
    /** An account's Mail group: Always Bcc, the folders it uses and its shared mailboxes. */
    @Serializable data class AlwaysBcc(val accountId: String) : SettingsPage
    @Serializable data class MailboxBehaviors(val accountId: String) : SettingsPage
    @Serializable data class SharedMailboxes(val accountId: String) : SettingsPage
    /** What the account signs and encrypts with, its OpenPGP key's own page, and importing a key or a certificate. */
    @Serializable data class Security(val accountId: String) : SettingsPage
    @Serializable data class SecurityKey(val accountId: String) : SettingsPage
    @Serializable data class ImportKey(val accountId: String) : SettingsPage
    @Serializable data class ImportCertificate(val accountId: String) : SettingsPage
    /** People's OpenPGP keys, one of them, and importing one. */
    @Serializable data object Keys : SettingsPage
    @Serializable data class Key(val fingerprint: String) : SettingsPage
    @Serializable data object ImportPublicKey : SettingsPage
    @Serializable data object Notifications : SettingsPage
    /** Every account's mail filters, and the one being made or changed (`AppState.filterForm`). */
    @Serializable data object Filters : SettingsPage
    @Serializable data object Filter : SettingsPage
    @Serializable data object BlockedSenders : SettingsPage
    @Serializable data object Appearance : SettingsPage
    @Serializable data object ProfilePictures : SettingsPage
    /** The senders and domains whose remote images always load. */
    @Serializable data object ImagesFrom : SettingsPage
    @Serializable data object Privacy : SettingsPage
    /** Privacy & Security › Gatekeeper: its switch for each account. */
    @Serializable data object Gatekeeper : SettingsPage
    @Serializable data object About : SettingsPage
    /** Every account under its Space, in order, and one Space. */
    @Serializable data object Accounts : SettingsPage
    @Serializable data class Space(val id: String) : SettingsPage
    /** Lists and swipes, Reading, Composing, and Filters and blocking. */
    @Serializable data object Lists : SettingsPage
    @Serializable data object Reading : SettingsPage
    @Serializable data object Composing : SettingsPage
    @Serializable data object Sorting : SettingsPage

    companion object {
        /**
         * Debug builds open a page of Settings at launch, for screenshots: `--es present settings
         * --es settings account|personal|signed-out|signature|addresses|addresses-imap|address|new-address|always-bcc|mailbox-behaviors|security|security-none|security-key|import-key|import-certificate|keys|key|key-changed|notifications|filters|
         * appearance|profile-pictures|images-from|privacy|gatekeeper|about|accounts|lists|reading|composing|sorting`
         * (`signed-out`: the account with its own servers, its password refused).
         */
        fun atLaunch(name: String?, work: String, personal: String): List<SettingsPage> = when (name) {
            "account" -> listOf(Account(work))
            "personal" -> listOf(Account(personal))
            "signature" -> listOf(Account(work), Signature(work, "sample-signature-work"))
            "addresses" -> listOf(Account(work), Addresses(work))
            "addresses-imap" -> listOf(Account(personal), Addresses(personal))
            "address" -> listOf(Account(work), Addresses(work), Address(work, "luan@gjokaj.dev"))
            "new-address" -> listOf(Account(personal), Addresses(personal), NewAddress(personal))
            "always-bcc" -> listOf(Account(work), AlwaysBcc(work))
            "mailbox-behaviors" -> listOf(Account(personal), MailboxBehaviors(personal))
            "security" -> listOf(Account(work), Security(work))
            "security-none" -> listOf(Account(personal), Security(personal))
            "security-key" -> listOf(Account(work), Security(work), SecurityKey(work))
            "import-key" -> listOf(Account(personal), Security(personal), ImportKey(personal))
            "import-certificate" -> listOf(Account(personal), Security(personal), ImportCertificate(personal))
            "keys" -> listOf(Privacy, Keys)
            "key" -> listOf(Privacy, Keys, Key(SampleSecurity.JONAH_KEY))
            "key-changed" -> listOf(Privacy, Keys, Key(SampleSecurity.ANA_NEW_KEY))
            "signed-out" -> listOf(Account(personal))
            "notifications" -> listOf(Notifications)
            "filters" -> listOf(Sorting, Filters)
            "blocked" -> listOf(Sorting, BlockedSenders)
            "appearance" -> listOf(Appearance)
            "profile-pictures" -> listOf(Appearance, ProfilePictures)
            "images-from" -> listOf(Reading, ImagesFrom)
            "privacy" -> listOf(Privacy)
            "gatekeeper" -> listOf(Privacy, Gatekeeper)
            "about" -> listOf(About)
            "spaces", "accounts" -> listOf(Accounts)
            "lists" -> listOf(Lists)
            "reading" -> listOf(Reading)
            "composing" -> listOf(Composing)
            "sorting" -> listOf(Sorting)
            else -> emptyList()
        }

        /** The pages the next Settings opens on (debug builds' launch); taken once. */
        @Volatile var pending: List<SettingsPage> = emptyList()

        /** Debug builds' launch: Settings starts scrolled to its end (`--es settingsAt bottom`), for screenshots of Backup. */
        @Volatile var startsAtBottom = false

        /** Debug builds' launch: Backup shows the review of a sample backup (`--ez backupReview true`), for screenshots. */
        @Volatile var showsBackupReview = false
    }
}

/** What a page of Settings would lose if the sheet closed: while [asks] is set it stays open, and asks first. */
class SheetGuard {
    var asks: (() -> Unit)? = null

    /** Whether closing is held back, once asked. */
    fun stops(): Boolean {
        val ask = asks ?: return false
        ask()
        return true
    }
}

/**
 * 08 · Settings as a full-height sheet, opened from the account menu (Inbox, Mailboxes) or the
 * tablet's sidebar: its pages are pushed inside it, with predictive back between them. On a
 * tablet ([centred], the window [width] by [height] dp) it is the centred page the composer is
 * there, as iPadOS presents it. The root's alerts show over it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(model: AppModel, state: AppState, centred: Boolean = false, width: Float = 0f, height: Float = 0f) {
    val nav = rememberNavController()
    val guard = remember { SheetGuard() }
    // Add account from Settings opens once the sheet has gone.
    DisposableEffect(Unit) { onDispose { model.settingsClosed() } }
    if (centred) {
        ComposeSheet(width, height) {
            Box(Modifier.fillMaxSize().background(NimbraTheme.colors.surfaceRaised).padding(top = 8.dp)) {
                // Back on the first page closes it; NavHost's own goes back a page before.
                BackHandler { if (!guard.stops()) model.closeSettings() }
                SettingsNav(model, state, nav, guard) { model.closeSettings() }
            }
        }
        return
    }
    val sheet = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // Dragged down or tapped outside with something to lose: it stays, and asks.
        confirmValueChange = { it != SheetValue.Hidden || !guard.stops() },
    )
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheet.hide() }.invokeOnCompletion { model.closeSettings() }
    }
    ModalBottomSheet(
        onDismissRequest = { model.closeSettings() },
        sheetState = sheet,
        containerColor = NimbraTheme.colors.surfaceRaised,
        contentColor = NimbraTheme.colors.textPrimary,
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            SettingsNav(model, state, nav, guard, close)
            BottomSheetDefaults.DragHandle(Modifier.align(Alignment.TopCenter).offset(y = (-16).dp), color = NimbraTheme.colors.textFaint)
        }
    }
}

@Composable
private fun SettingsNav(model: AppModel, state: AppState, nav: NavHostController, guard: SheetGuard, close: () -> Unit) {
    // From the composer, Addresses or a new signature on their own, with Close.
    val start: SettingsPage = remember {
        when (val opening = state.settingsOpening) {
            SettingsOpening.Home -> SettingsPage.Home
            is SettingsOpening.Addresses -> SettingsPage.Addresses(opening.accountId)
            is SettingsOpening.NewSignature -> SettingsPage.Signature(opening.accountId, null)
            is SettingsOpening.Key -> SettingsPage.Key(opening.fingerprint)
            is SettingsOpening.Security -> SettingsPage.Security(opening.accountId)
        }
    }
    val back: () -> Unit = { if (!nav.popBackStack()) close() }
    val open: (SettingsPage) -> Unit = { nav.navigate(it) }
    // The first page of the sheet: nothing under it, so it closes rather than goes back.
    val isStart: @Composable (NavBackStackEntry) -> Boolean = { entry ->
        remember(entry) { nav.currentBackStack.value.none { it.destination.route != null && it !== entry && it.destination.parent != null } }
    }
    NavHost(nav, startDestination = start) {
        composable<SettingsPage.Home> {
            LaunchedEffect(Unit) {
                model.loadKeyBook()
                model.loadFilters()
            }
            SettingsView(state, open, signIn = { signInAgain(model, it, open) }, close = close)
        }
        composable<SettingsPage.Account> { entry ->
            AccountSettingsScreen(model, state, entry.toRoute<SettingsPage.Account>().id, open, back)
        }
        composable<SettingsPage.Signature> { entry ->
            val page = entry.toRoute<SettingsPage.Signature>()
            SignatureEditorScreen(model, state, page.accountId, page.id, isStart(entry), guard, close, back)
        }
        composable<SettingsPage.Addresses> { entry ->
            AddressesScreen(model, state, entry.toRoute<SettingsPage.Addresses>().accountId, isStart(entry), open, back)
        }
        composable<SettingsPage.NewAddress> { entry -> NewAddressScreen(model, entry.toRoute<SettingsPage.NewAddress>().accountId, back) }
        composable<SettingsPage.Address> { entry ->
            val page = entry.toRoute<SettingsPage.Address>()
            AddressScreen(model, state, page.accountId, page.address, back)
        }
        composable<SettingsPage.AlwaysBcc> { entry -> AlwaysBccScreen(model, state, entry.toRoute<SettingsPage.AlwaysBcc>().accountId, back) }
        composable<SettingsPage.MailboxBehaviors> { entry ->
            MailboxBehaviorsScreen(model, state, entry.toRoute<SettingsPage.MailboxBehaviors>().accountId, back)
        }
        composable<SettingsPage.SharedMailboxes> { entry ->
            SharedMailboxesScreen(model, state, entry.toRoute<SettingsPage.SharedMailboxes>().accountId, back)
        }
        composable<SettingsPage.Security> { entry ->
            SecurityScreen(model, state, entry.toRoute<SettingsPage.Security>().accountId, isStart(entry), open, back)
        }
        composable<SettingsPage.SecurityKey> { entry -> SecurityKeyScreen(model, state, entry.toRoute<SettingsPage.SecurityKey>().accountId, back) }
        composable<SettingsPage.ImportKey> { entry -> ImportKeyScreen(model, entry.toRoute<SettingsPage.ImportKey>().accountId, back) }
        composable<SettingsPage.ImportCertificate> { entry ->
            ImportCertificateScreen(model, entry.toRoute<SettingsPage.ImportCertificate>().accountId, back)
        }
        composable<SettingsPage.Keys> { KeysScreen(model, state, open, back) }
        composable<SettingsPage.Key> { entry -> KeyScreen(model, entry.toRoute<SettingsPage.Key>().fingerprint, isStart(entry), back) }
        composable<SettingsPage.ImportPublicKey> { ImportPublicKeyScreen(model, back) }
        composable<SettingsPage.Notifications> { NotificationSettingsScreen(model, state, back) }
        composable<SettingsPage.Filters> { FiltersScreen(model, state, openForm = { open(SettingsPage.Filter) }, onBack = back) }
        composable<SettingsPage.Filter> {
            // Kept while the page goes, once the filter is saved, deleted or its account is gone.
            var form by remember { mutableStateOf(state.filterForm) }
            LaunchedEffect(state.filterForm) { if (state.filterForm == null) back() else form = state.filterForm }
            form?.let { FilterFormScreen(model, state, it, SheetLeading.Back, back) }
        }
        composable<SettingsPage.BlockedSenders> {
            BlockedSendersScreen(
                state = state,
                onShow = { model.showBlocked() },
                onUnblock = { address, account -> model.unblockAddress(address, account) },
                onBack = back,
            )
        }
        composable<SettingsPage.Appearance> { AppearanceSettingsScreen(model, state, open, back) }
        composable<SettingsPage.ProfilePictures> { ProfilePicturesScreen(model, state, back) }
        composable<SettingsPage.ImagesFrom> { ImagesFromScreen(model, state, back) }
        composable<SettingsPage.Privacy> { PrivacySettingsScreen(model, state, open, back) }
        composable<SettingsPage.Gatekeeper> { GatekeeperSettingsScreen(model, state, back) }
        composable<SettingsPage.About> { AboutScreen(model, state, back) }
        composable<SettingsPage.Accounts> { AccountsSettingsScreen(model, state, open, back) }
        composable<SettingsPage.Space> { entry -> SpaceSettingsScreen(model, state, entry.toRoute<SettingsPage.Space>().id, back) }
        composable<SettingsPage.Lists> { ListSettingsScreen(model, state, back) }
        composable<SettingsPage.Reading> { ReadingSettingsScreen(model, state, open, back) }
        composable<SettingsPage.Composing> { ComposingSettingsScreen(model, state, back) }
        composable<SettingsPage.Sorting> { SortingSettingsScreen(state, open, back) }
    }
    // Once the graph is set: the pages a debug launch asked for.
    LaunchedEffect(Unit) {
        val pages = SettingsPage.pending
        SettingsPage.pending = emptyList()
        pages.forEach { nav.navigate(it) }
    }
}
