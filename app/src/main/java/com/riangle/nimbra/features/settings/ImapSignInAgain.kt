package com.riangle.nimbra.features.settings

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Account
import com.riangle.nimbra.core.AccountKind
import com.riangle.nimbra.design.FieldRow
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.NoticeLink
import com.riangle.nimbra.design.NoticeRow
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SectionHeader
import com.riangle.nimbra.design.text
import com.riangle.nimbra.features.addaccount.EyeButton
import com.riangle.nimbra.features.addaccount.appPasswordLink
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.ImapSetup
import com.riangle.nimbra.model.PasswordRefusal
import com.riangle.nimbra.model.isFastmail
import com.riangle.nimbra.model.updateImapPassword
import com.riangle.nimbra.model.updateJmapToken
import kotlinx.coroutines.launch

/**
 * Settings, Account's Sign in again for an account with its own servers whose password
 * stopped working: a new password, checked with both servers (`updateImapPassword`), as
 * 10 · IMAP setup asks for it. A Fastmail account whose API token was revoked or expired takes
 * a new token instead, and another JMAP account its password or an API key (`updateJmapToken`
 * for both). A refused password or token keeps the old one and says so here. [isFirst]: its
 * first sign-in on this phone (it came with imported settings), so nothing stopped working.
 */
@Composable
fun ImapSignInAgain(account: Account, model: AppModel, modifier: Modifier = Modifier, isFirst: Boolean = false) {
    val colors = NimbraTheme.colors
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val field = remember { FocusRequester() }
    var password by remember { mutableStateOf("") }
    var showsPassword by remember { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<PasswordRefusal?>(null) }
    // A Fastmail account signs in with an API token, not a password.
    val isToken = account.isFastmail

    val submit: () -> Unit = submit@{
        if (password.isEmpty() || isChecking) return@submit
        focus.clearFocus()
        isChecking = true
        scope.launch {
            val refused = if (account.kind == AccountKind.JMAP) {
                model.updateJmapToken(account.id, password)
            } else {
                model.updateImapPassword(account.id, password)
            }
            refusal = refused
            isChecking = false
            if (refused == null) {
                password = ""
                return@launch
            }
            // TalkBack reads the refusal instead, which moving the focus would cut off.
            val talkBack = context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true
            if (!talkBack) field.requestFocus()
        }
    }

    Column(modifier.fillMaxWidth()) {
        if (!isFirst) SectionHeader(stringResource(R.string.sign_in_again), Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp, bottom = 8.dp))
        GroupCard(Modifier.alpha(if (isChecking) 0.5f else 1f)) {
            FieldRow(
                label = stringResource(if (isToken) R.string.imap_api_token else R.string.imap_password),
                value = password,
                onValueChange = { password = it },
                divider = false,
                enabled = !isChecking,
                placeholder = stringResource(R.string.imap_required),
                fieldModifier = Modifier
                    .focusRequester(field)
                    .then(if (isToken) Modifier else Modifier.semantics { contentType = ContentType.Password }),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = if (showsPassword) KeyboardType.Text else KeyboardType.Password,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                visualTransformation = if (showsPassword) VisualTransformation.None else PasswordVisualTransformation(),
                accessory = { EyeButton(isToken, showsPassword) { showsPassword = !showsPassword } },
            )
        }
        Column(Modifier.padding(top = 8.dp)) {
            val refused = refusal
            when {
                refused != null -> GroupCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    NoticeRow(NimbraIcon.Alert, colors.accentAmber, refused.message.text(), link = refused.appPasswordLink())
                }
                isToken -> {
                    GroupCard {
                        NoticeRow(
                            icon = NimbraIcon.Key,
                            iconColor = colors.accent,
                            text = stringResource(if (isFirst) R.string.imap_token_help else R.string.sign_in_again_token),
                            textColor = colors.textSecondary,
                            link = NoticeLink(
                                stringResource(R.string.imap_make_token),
                                stringResource(R.string.imap_make_token_label),
                                ImapSetup.FASTMAIL_TOKENS,
                            ),
                        )
                    }
                    GroupFootnote(stringResource(R.string.imap_token_footnote), Modifier.padding(top = 8.dp))
                }
                isFirst && account.kind == AccountKind.JMAP -> GroupFootnote(stringResource(R.string.imap_jmap_password_footnote))
                isFirst -> GroupFootnote(stringResource(R.string.imap_password_footnote))
                account.kind == AccountKind.JMAP -> GroupFootnote(stringResource(R.string.sign_in_again_jmap_footnote))
                else -> GroupFootnote(stringResource(R.string.sign_in_again_footnote))
            }
        }
        PrimaryButton(
            stringResource(if (isChecking) R.string.imap_checking else R.string.imap_sign_in),
            onClick = submit,
            enabled = !isChecking && password.isNotEmpty(),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
