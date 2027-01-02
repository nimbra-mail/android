package com.riangle.nimbra.features.addaccount

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton as DialogButton
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.AppPasswordProvider
import com.riangle.nimbra.core.ServerSecurity
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.NoticeLink
import com.riangle.nimbra.design.NoticeRow
import com.riangle.nimbra.design.PickerRow
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SheetNavBar
import com.riangle.nimbra.design.SheetTitle
import com.riangle.nimbra.design.outset
import com.riangle.nimbra.design.text
import com.riangle.nimbra.engine.OAuthProvider
import com.riangle.nimbra.engine.helpUrl
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.signIn
import com.riangle.nimbra.model.ImapSetup
import com.riangle.nimbra.model.ServerFields
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.launch

/**
 * 10 · IMAP setup: the address and password; Finding servers while Nimbra looks for them and
 * checks the password; the Servers typed in when they cannot be found; and what went wrong
 * (Error). An address with a JMAP server (Fastmail's) takes an API token in the password's
 * place, with where to make one; a password (IMAP) stays a choice.
 *
 * The Gmail form ([gmail]) asks for the address and an app password, with where to make one,
 * while Google's sign-in is closed to new accounts; Google sign-in stays under it for those
 * who signed in with Google before ([isSigningIn] while its page is out).
 *
 * [onLeave] goes back to the providers, or closes the sheet; [onDone] closes it once the
 * account was added.
 */
@Composable
fun ImapSetupScreen(
    model: AppModel,
    gmail: Boolean,
    isSigningIn: Boolean,
    /** The bar's button; null on its own in the sheet, which the handle and Back close. */
    leading: SheetLeading?,
    onLeave: () -> Unit,
    onDone: () -> Unit,
) {
    // The password lives only here and in the engine: never in saved state.
    val setup = remember(gmail) { ImapSetup(gmail) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val fields = remember { Fields() }
    var showsPassword by remember { mutableStateOf(false) }
    // The field to focus once the form is back from the signing-in page (laid out again).
    var focusNext by remember { mutableStateOf<FocusRequester?>(null) }
    val accounts by remember(model) { model.state.map { state -> state.allAccounts.map { it.email.lowercase() } } }
        .collectAsStateWithLifecycle(model.state.value.allAccounts.map { it.email.lowercase() })
    val address = setup.email.trim()
    val isListed = address.lowercase() in accounts
    // Whether the address was listed already when Sign in was tapped (so being listed says nothing).
    val listedBefore = remember(setup.isChecking) { isListed }

    LaunchedEffect(setup.isDone) { if (setup.isDone) onDone() }
    LaunchedEffect(Unit) {
        awaitFrame()
        // `--es imapDemo signing-in`: the page shown while it signs in.
        if (ImapSetup.demoLaunch == "signing-in") {
            ImapSetup.demoLaunch = null
            setup.email = "ana@gmail.com"
            setup.notice = ImapSetup.Notice.Checking
            return@LaunchedEffect
        }
        if (ImapSetup.demoLaunch == "certificate") {
            ImapSetup.demoLaunch = null
            setup.email = "ana@studio.example"
            setup.password = "demo-password"
            setup.enterServers()
            setup.incoming = setup.incoming.copy(host = "mail.studio.example")
            setup.outgoing = setup.outgoing.copy(host = "smtp.studio.example")
            setup.submit(model)
            return@LaunchedEffect
        }
        fields.email.requestFocus()
    }
    BackHandler(enabled = setup.step == ImapSetup.Step.Servers) { setup.backToForm() }
    setup.confirming?.let { offer ->
        CertificateDialog(
            offer = offer,
            use = { scope.launch { setup.useCertificateName(offer, model) } },
            dismiss = { setup.confirming = null },
        )
    }

    val submit: () -> Unit = submit@{
        if (!setup.canSubmit) return@submit
        focus.clearFocus()
        scope.launch {
            setup.submit(model)
            // TalkBack reads the notice instead, which moving the focus would cut off.
            val talkBack = context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
            if (talkBack) return@launch
            if (setup.step == ImapSetup.Step.Form) {
                val notice = setup.notice
                if (notice is ImapSetup.Notice.Refused || notice == ImapSetup.Notice.UseToken) focusNext = fields.secret
            } else if (setup.asksICloudAddress && setup.username.isEmpty()) {
                // An iCloud+ custom domain: its iCloud address goes in the User name.
                focusNext = fields.username
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        val onServers = setup.step == ImapSetup.Step.Servers
        val title = stringResource(if (setup.gmail) R.string.provider_gmail else R.string.another_address)
        val button = if (onServers) SheetLeading.Back else leading
        if (button == null) {
            SheetTitle(title, Modifier.padding(top = 8.dp, bottom = 4.dp))
        } else {
            SheetNavBar(title, button, { if (onServers) setup.backToForm() else onLeave() })
        }
        // Signing in, then the first mail: no fields to look at meanwhile (kept up as the sheet
        // closes). A refusal brings the form back with what went wrong.
        Crossfade(
            targetState = setup.isChecking || setup.isDone,
            modifier = Modifier.fillMaxWidth().weight(1f),
            animationSpec = tween(300),
            label = "signing in",
        ) { signingIn ->
            if (signingIn) {
                SigningInView(address, isLoadingMail = isListed && !listedBefore, usesToken = setup.usesToken)
                return@Crossfade
            }
            LaunchedEffect(focusNext) {
                focusNext?.requestFocus()
                focusNext = null
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    // Outside the padding: its clip would cut the button's glow.
                    .animateContentSize()
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (setup.step) {
                    ImapSetup.Step.Form -> Form(setup, model, isSigningIn, fields, showsPassword, { showsPassword = !showsPassword }, submit)
                    ImapSetup.Step.Servers -> Servers(setup, fields, submit)
                }
            }
        }
    }
}

/** The fields the screen moves the focus to. */
private class Fields {
    val email = FocusRequester()
    val secret = FocusRequester()
    val incomingHost = FocusRequester()
    val incomingPort = FocusRequester()
    val outgoingHost = FocusRequester()
    val outgoingPort = FocusRequester()
    val username = FocusRequester()
}

// Address and password

@Composable
private fun ColumnScope.Form(
    setup: ImapSetup,
    model: AppModel,
    isSigningIn: Boolean,
    fields: Fields,
    showsPassword: Boolean,
    onEye: () -> Unit,
    submit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var emailFocused by remember { mutableStateOf(false) }
    GroupCard(Modifier.alpha(if (setup.isChecking) 0.5f else 1f)) {
        FieldRow(
            label = stringResource(R.string.imap_email),
            value = setup.email,
            onValueChange = { setup.email = it },
            divider = false,
            enabled = !setup.isChecking,
            placeholder = stringResource(if (setup.gmail) R.string.imap_gmail_prompt else R.string.imap_email_prompt),
            fieldModifier = Modifier
                .focusRequester(fields.email)
                .semantics { contentType = ContentType.Username + ContentType.EmailAddress }
                .onFocusChanged { state ->
                    // The address is typed: ask whether it has a JMAP server (Fastmail's, say).
                    if (emailFocused && !state.isFocused) scope.launch { setup.lookUpJmap(model) }
                    emailFocused = state.isFocused
                },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { fields.secret.requestFocus() }),
        )
        SecretRow(setup, fields, showsPassword, onEye, submit)
    }

    setup.notice?.let { NoticeCard(it, setup.usesToken) { offer -> setup.confirming = offer } }
    when {
        setup.gmail -> if (setup.notice == null) AppPasswordHelp()
        setup.usesToken -> TokenHelp()
        setup.usesJmapPassword && setup.notice == null -> GroupFootnote(stringResource(R.string.imap_jmap_password_footnote))
        setup.notice == null -> GroupFootnote(stringResource(R.string.imap_password_footnote))
    }

    Spacer(Modifier.height(8.dp))
    SignInButton(setup, submit)

    if (!setup.isChecking) {
        when {
            // For those who signed in with Google before: they take no new place under
            // Google's cap. The sheet closes once the account is in.
            setup.gmail -> TextButton(stringResource(R.string.imap_use_google_sign_in), enabled = !isSigningIn) {
                model.signIn(OAuthProvider.Google)
            }
            setup.usesToken -> TextButton(stringResource(R.string.imap_use_password)) { setup.choosePassword() }
            setup.usesJmapPassword -> TextButton(stringResource(R.string.imap_use_imap)) { setup.choosePassword() }
            else -> {
                val jmap = setup.jmap
                if (jmap != null && setup.usesPassword) {
                    val title = if (jmap.fastmail) R.string.imap_use_token else R.string.imap_use_jmap
                    TextButton(stringResource(title)) { setup.chooseToken() }
                }
                TextButton(stringResource(R.string.imap_enter_servers)) {
                    setup.enterServers()
                    fields.incomingHost.requestFocusSoon(scope)
                }
            }
        }
    }
}

/**
 * The password, or the API token for an address with a JMAP server: one row, so the focus
 * stays in it when it turns from one to the other.
 */
@Composable
private fun SecretRow(setup: ImapSetup, fields: Fields, showsPassword: Boolean, onEye: () -> Unit, submit: () -> Unit) {
    val token = setup.usesToken
    FieldRow(
        label = stringResource(
            when {
                token -> R.string.imap_api_token
                setup.gmail -> R.string.imap_app_password
                else -> R.string.imap_password
            },
        ),
        value = if (token) setup.token else setup.password,
        onValueChange = { if (token) setup.token = it else setup.password = it },
        divider = true,
        enabled = !setup.isChecking,
        placeholder = stringResource(if (setup.gmail) R.string.imap_app_password_prompt else R.string.imap_required),
        // A token is no password to fill in or save.
        fieldModifier = Modifier
            .focusRequester(fields.secret)
            .then(if (token) Modifier else Modifier.semantics { contentType = ContentType.Password }),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = if (showsPassword) KeyboardType.Text else KeyboardType.Password,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { submit() }),
        visualTransformation = if (showsPassword) VisualTransformation.None else PasswordVisualTransformation(),
        accessory = { EyeButton(token, showsPassword, onEye) },
    )
}

/** Shows the password or token as text, and hides it again. */
@Composable
internal fun EyeButton(token: Boolean, shown: Boolean, onClick: () -> Unit) {
    val colors = NimbraTheme.colors
    val label = stringResource(
        when {
            token && shown -> R.string.imap_hide_token
            token -> R.string.imap_show_token
            shown -> R.string.imap_hide_password
            else -> R.string.imap_show_password
        },
    )
    Box(
        Modifier
            .padding(start = 12.dp)
            .outset(12.dp)
            .size(44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(NimbraIcon.Eye, tint = if (shown) colors.accent else colors.textSecondary)
    }
}

/** Where Fastmail's token comes from (with a link to its token page), and what it needs. */
@Composable
private fun TokenHelp() {
    GroupCard {
        NoticeRow(
            icon = NimbraIcon.Key,
            iconColor = NimbraTheme.colors.accent,
            text = stringResource(R.string.imap_token_help),
            textColor = NimbraTheme.colors.textSecondary,
            link = NoticeLink(
                stringResource(R.string.imap_make_token),
                stringResource(R.string.imap_make_token_label),
                ImapSetup.FASTMAIL_TOKENS,
            ),
        )
    }
    GroupFootnote(stringResource(R.string.imap_token_footnote))
}

/**
 * Why Gmail takes an app password for now, with Google's page for making one and the help
 * page's steps (as the Mac's Gmail form).
 */
@Composable
private fun AppPasswordHelp() {
    val make = stringResource(R.string.imap_make_app_password)
    val steps = stringResource(R.string.imap_step_by_step)
    GroupCard {
        NoticeRow(
            icon = NimbraIcon.Key,
            iconColor = NimbraTheme.colors.accent,
            title = stringResource(R.string.imap_google_review_title),
            text = stringResource(R.string.imap_google_review_body),
            textColor = NimbraTheme.colors.textSecondary,
            links = listOf(
                NoticeLink(make, make, ImapSetup.GOOGLE_APP_PASSWORDS),
                NoticeLink(steps, steps, AppPasswordProvider.GOOGLE.helpUrl),
            ),
        )
    }
}

@Composable
private fun TextButton(title: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        title,
        style = NimbraTextStyle.BodyMedium.style,
        color = NimbraTheme.colors.accent,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
    )
}

// Servers

@Composable
private fun ColumnScope.Servers(setup: ImapSetup, fields: Fields, submit: () -> Unit) {
    setup.notice?.let { NoticeCard(it, setup.usesToken) { offer -> setup.confirming = offer } }
    SectionHeader(stringResource(R.string.imap_incoming), Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp))
    ServerCard(setup, setup.incoming, { setup.incoming = it }, fields.incomingHost, fields.incomingPort)
    SectionHeader(stringResource(R.string.imap_outgoing), Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp))
    ServerCard(setup, setup.outgoing, { setup.outgoing = it }, fields.outgoingHost, fields.outgoingPort)
    GroupCard(Modifier.padding(top = 8.dp)) {
        FieldRow(
            label = stringResource(R.string.imap_username),
            value = setup.username,
            onValueChange = { setup.username = it },
            divider = false,
            enabled = !setup.isChecking,
            placeholder = stringResource(if (setup.asksICloudAddress) R.string.imap_icloud_prompt else R.string.imap_username_prompt),
            fieldModifier = Modifier.focusRequester(fields.username).semantics { contentType = ContentType.Username },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { submit() }),
        )
    }
    Spacer(Modifier.height(4.dp))
    SignInButton(setup, submit)
}

@Composable
private fun ServerCard(
    setup: ImapSetup,
    server: ServerFields,
    onChange: (ServerFields) -> Unit,
    host: FocusRequester,
    port: FocusRequester,
) {
    GroupCard(Modifier.alpha(if (setup.isChecking) 0.5f else 1f)) {
        FieldRow(
            label = stringResource(R.string.imap_server),
            value = server.host,
            onValueChange = { onChange(server.copy(host = it)) },
            divider = false,
            enabled = !setup.isChecking,
            placeholder = server.suggestion,
            fieldModifier = Modifier.focusRequester(host),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { port.requestFocus() }),
        )
        FieldRow(
            label = stringResource(R.string.imap_port),
            value = if (server.port == 0) "" else server.port.toString(),
            onValueChange = { typed ->
                val digits = typed.filter { it.isDigit() }.take(5)
                onChange(server.copy(port = digits.toIntOrNull() ?: 0))
            },
            divider = true,
            enabled = !setup.isChecking,
            fieldModifier = Modifier.focusRequester(port),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        )
        PickerRow(
            title = stringResource(R.string.imap_security),
            selection = server.security,
            options = listOf(
                ServerSecurity.TLS to stringResource(R.string.imap_security_tls),
                ServerSecurity.START_TLS to stringResource(R.string.imap_security_starttls),
            ),
            onSelect = { onChange(server.secured(it)) },
            enabled = !setup.isChecking,
        )
    }
}

// Shared

@Composable
private fun SignInButton(setup: ImapSetup, submit: () -> Unit) {
    PrimaryButton(
        stringResource(if (setup.isChecking) R.string.imap_checking else R.string.imap_sign_in),
        onClick = submit,
        enabled = setup.canSubmit,
    )
}

/** What the notice says; TalkBack reads it as it changes. [onUse] asks to use the name a certificate is for. */
@Composable
private fun NoticeCard(notice: ImapSetup.Notice, usesToken: Boolean, onUse: (ImapSetup.CertificateOffer) -> Unit) {
    val colors = NimbraTheme.colors
    GroupCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when (notice) {
            ImapSetup.Notice.Checking -> NoticeRow(
                icon = NimbraIcon.Loader,
                iconColor = colors.accent,
                text = stringResource(if (usesToken) R.string.imap_checking_token else R.string.imap_checking_password),
                textColor = colors.textSecondary,
                spins = true,
            )
            ImapSetup.Notice.UseToken -> NoticeRow(NimbraIcon.Key, colors.accent, stringResource(R.string.imap_notice_use_token))
            ImapSetup.Notice.NotFound -> NoticeRow(NimbraIcon.Alert, colors.accentAmber, stringResource(R.string.imap_not_found))
            is ImapSetup.Notice.Failed -> NoticeRow(NimbraIcon.Alert, colors.accentRose, notice.message.text())
            is ImapSetup.Notice.Refused -> NoticeRow(
                NimbraIcon.Alert,
                colors.accentRose,
                notice.refusal.message.text(),
                link = notice.refusal.appPasswordLink(),
            )
            is ImapSetup.Notice.Certificate -> {
                NoticeRow(NimbraIcon.Alert, colors.accentAmber, notice.offer.message.text())
                // The Mac's offer: the name goes in once it is confirmed.
                Text(
                    stringResource(R.string.certificate_use, notice.offer.name),
                    style = NimbraTextStyle.SubheadMedium.style,
                    color = colors.accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pulledUp(10.dp)
                        .clickable(role = Role.Button) { onUse(notice.offer) }
                        .heightIn(min = 44.dp)
                        .wrapContentHeight(Alignment.CenterVertically)
                        .padding(start = 48.dp, end = 16.dp, bottom = 4.dp),
                )
            }
        }
    }
}

/**
 * A certificate for another name: the Mac's offer, asked before it is used. Use puts the name
 * in its server's field and checks the account again ([use]).
 */
@Composable
private fun CertificateDialog(offer: ImapSetup.CertificateOffer, use: () -> Unit, dismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = colors.surfaceRaised,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = { Text(stringResource(R.string.certificate_use_question, offer.name), style = NimbraTextStyle.Headline.style) },
        text = { Text(offer.message.text(), style = NimbraTextStyle.Subhead.style) },
        confirmButton = {
            DialogButton(onClick = use) {
                Text(stringResource(R.string.certificate_use, offer.name), style = NimbraTextStyle.BodyMedium.style, color = colors.accent)
            }
        },
        dismissButton = {
            DialogButton(onClick = dismiss) {
                Text(stringResource(R.string.cancel), style = NimbraTextStyle.Body.style, color = colors.accent)
            }
        },
    )
}

/** Takes [by] less at the top, drawn that much higher: a row tucked under the one above. */
private fun Modifier.pulledUp(by: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val px = by.roundToPx()
    layout(placeable.width, maxOf(placeable.height - px, 0)) { placeable.place(0, -px) }
}

/** Focuses a field the step just put on screen, once it is laid out. */
private fun FocusRequester.requestFocusSoon(scope: CoroutineScope) {
    scope.launch {
        awaitFrame()
        requestFocus()
    }
}
