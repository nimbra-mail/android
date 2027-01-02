package com.riangle.nimbra.features.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.design.GlassIconButton
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SearchField
import com.riangle.nimbra.features.inbox.ChromeRow
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.entries
import com.riangle.nimbra.model.forgetDeletedTemplate
import com.riangle.nimbra.model.isEmpty
import com.riangle.nimbra.model.showTemplates
import com.riangle.nimbra.model.startCompose

/**
 * Templates, among the mailboxes (iOS: TemplatesView): every template, to start a message with one, search,
 * rename and delete them. The message closed, this page is back under it.
 */
@Composable
fun TemplatesScreen(model: AppModel, state: AppState, bottomInset: Dp, onBack: () -> Unit, phoneLeading: (@Composable () -> Unit)? = null) {
    val colors = NimbraTheme.colors
    val templates = state.templates
    var query by rememberSaveable { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<MailTemplate?>(null) }
    LaunchedEffect(Unit) { model.showTemplates() }
    val bottom = maxOf(bottomInset, WindowInsets.ime.asPaddingValues().calculateBottomPadding() + 16.dp)
    Column(Modifier.fillMaxSize().background(colors.bgList).statusBarsPadding()) {
        ChromeRow(
            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
            leading = { phoneLeading?.invoke() ?: GlassIconButton(NimbraIcon.Back, stringResource(R.string.back), onBack) },
            title = { NavTitle(stringResource(R.string.template_title)) },
        )
        if (!templates.saved.isNullOrEmpty()) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.template_search),
                clearLabel = stringResource(R.string.search_clear),
                closes = true,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).onFocusChanged {
                    if (it.hasFocus && !isSearching) model.forgetDeletedTemplate()
                    isSearching = it.hasFocus
                },
            )
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
            when {
                // Not read yet: nothing to say.
                templates.saved == null -> Unit
                templates.isEmpty -> item(key = "empty") {
                    NoTemplates()
                    PrimaryButton(
                        stringResource(R.string.compose_new_message),
                        onClick = { model.startCompose() },
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
                    )
                }
                else -> {
                    if (!isSearching && query.isEmpty() && templates.saved.isNotEmpty()) {
                        item(key = "intro") {
                            Text(
                                stringResource(R.string.template_tap_to_start),
                                style = NimbraTextStyle.Subhead.style,
                                color = colors.textSecondary,
                                modifier = Modifier.animateItem().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                            )
                        }
                    }
                    templateRows(
                        templates.entries(query),
                        model,
                        lines = 2,
                        onPick = {
                            model.forgetDeletedTemplate()
                            model.startCompose(it)
                        },
                        onRename = { renaming = it },
                    )
                    if (query.isEmpty()) {
                        item(key = "each-device") {
                            Text(
                                stringResource(R.string.template_each_device),
                                style = NimbraTextStyle.Footnote.style,
                                color = colors.textTertiary,
                                modifier = Modifier.animateItem().padding(horizontal = 20.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    renaming?.let { template -> RenameTemplateSheet(model, template) { renaming = null } }
}
