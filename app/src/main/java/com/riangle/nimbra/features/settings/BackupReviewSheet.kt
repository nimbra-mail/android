package com.riangle.nimbra.features.settings

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SheetNavBar
import com.riangle.nimbra.design.text
import com.riangle.nimbra.model.PendingBackupImport
import com.riangle.nimbra.model.addedFiltersSentence
import com.riangle.nimbra.model.addedTemplatesSentence
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Settings › Backup › Import (iOS: BackupReviewSheet): what importing the file picked does,
 * before anything changes, in the Mac's words: the accounts here whose setup it replaces, the
 * ones it adds signed out (to sign in to after), and the ones it cannot add. Replace imports it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupReviewSheet(pending: PendingBackupImport, onDismiss: () -> Unit, onReplace: () -> Unit) {
    val colors = NimbraTheme.colors
    // As tall as what it says, up to the screen: Replace stays in view under the lists, which scroll.
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: (then: () -> Unit) -> Unit = { then ->
        scope.launch { sheet.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }
    val review = pending.review
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
    ) {
        Column(Modifier.navigationBarsPadding()) {
            SheetNavBar(stringResource(R.string.backup_review_title), SheetLeading.Close, { close {} })
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // What it replaces, as the Mac's dialog says it, its Spaces when it brings some, and the templates it adds.
                val summary = if (review.accounts.isEmpty()) {
                    stringResource(R.string.backup_review_summary, pending.name)
                } else {
                    stringResource(R.string.backup_review_summary_accounts, pending.name, listed(review.accounts))
                }
                val spaces = if (review.spaces > 0u) pluralStringResource(R.plurals.backup_replace_spaces, review.spaces.toInt(), review.spaces.toInt()) else null
                val filters = addedFiltersSentence(review).map { it.text() }
                val templates = addedTemplatesSentence(review).map { it.text() }
                GroupFootnote((listOfNotNull(summary, spaces) + filters + templates).joinToString(" "))
                Addresses(stringResource(R.string.backup_accounts_here_header), review.accounts, NimbraIcon.User)
                if (review.added.isNotEmpty()) {
                    Addresses(stringResource(R.string.backup_added_header), review.added, NimbraIcon.Plus)
                    GroupFootnote(stringResource(R.string.backup_added_footnote, listed(review.added)))
                }
                if (review.missing.isNotEmpty()) {
                    Addresses(stringResource(R.string.backup_not_here_header), review.missing, NimbraIcon.Alert)
                    GroupFootnote(
                        stringResource(
                            if (review.missing.size == 1) R.string.backup_missing_one_footnote else R.string.backup_missing_many_footnote,
                            listed(review.missing),
                        ),
                    )
                }
            }
            PrimaryButton(stringResource(R.string.backup_replace), { close(onReplace) }, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp))
        }
    }
}

/** A list of addresses under its overline, one row each; nothing when it is empty. */
@Composable
private fun Addresses(title: String, list: List<String>, icon: NimbraIcon) {
    if (list.isEmpty()) return
    SettingsHeader(title)
    GroupCard {
        list.forEachIndexed { index, address -> ListRow(address, icon = icon, divider = index > 0) }
    }
}

/** Addresses as a sentence lists them: "a, b and c". */
fun listed(addresses: List<String>): String = ListFormatter.getInstance(Locale.getDefault()).format(addresses)
