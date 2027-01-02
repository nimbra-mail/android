package com.riangle.nimbra.features.filters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.SheetNavBar
import com.riangle.nimbra.design.ThreadRowView
import com.riangle.nimbra.design.engineColor
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.displayName
import com.riangle.nimbra.model.FilterCount
import com.riangle.nimbra.model.FilterForm
import com.riangle.nimbra.model.labelColor
import com.riangle.nimbra.model.labelNames

/** The mail a filter catches now, newest first, to look at only (iOS: CaughtMailView). */
@Composable
internal fun CaughtMailScreen(state: AppState, form: FilterForm, onBack: () -> Unit) {
    val caught = form.caught
    val rows = caught?.rows
    val count = (form.count as? FilterCount.Known)?.count ?: rows?.size ?: 0
    Column(Modifier.fillMaxSize()) {
        SheetNavBar(
            if (count >= FilterCount.MOST) "%,d+".format(FilterCount.MOST) else pluralStringResource(R.plurals.message_count, count, count),
            SheetLeading.Back, onBack,
        )
        if (caught != null && rows == null) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = NimbraTheme.colors.accent) }
        }
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), verticalArrangement = Arrangement.Top) {
            items(rows.orEmpty(), key = { it.id }) { row ->
                val labels = state.labelNames(row, form.accountId)
                ThreadRowView(row, onClick = null, accountId = form.accountId, labels = labels, labelDot = labels.firstOrNull()?.let { engineColor(state.labelColor(it, form.accountId)) })
            }
            val note = when {
                caught?.failed == true -> R.string.search_not_searched
                caught?.hasMore == true -> R.string.filters_newest
                else -> null
            }
            if (note != null) {
                item(key = "note") {
                    val name = state.account(form.accountId)?.displayName.orEmpty()
                    GroupFootnote(stringResource(note, name), Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }
        }
    }
}
