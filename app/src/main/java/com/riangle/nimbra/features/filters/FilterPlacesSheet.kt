package com.riangle.nimbra.features.filters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.LabelRow
import com.riangle.nimbra.design.NavTitle
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.labelTint
import com.riangle.nimbra.model.FilterForm
import com.riangle.nimbra.model.MailLabel
import kotlinx.coroutines.launch

/** Where a filter puts mail (iOS: FilterPlacesSheet): the labels it adds, each on or off until Done; or the one folder it moves to, None to clear it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterPlacesSheet(labels: List<MailLabel>, form: FilterForm, onDismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
    ) {
        Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            NavTitle(
                stringResource(if (form.hasLabels) R.string.filters_label else R.string.filters_move),
                Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(vertical = 4.dp),
            )
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (labels.isEmpty() && form.places.isEmpty()) {
                    Text(
                        stringResource(if (form.hasLabels) R.string.no_labels_yet else R.string.nowhere_to_move),
                        style = NimbraTextStyle.Subhead.style, color = colors.textTertiary, modifier = Modifier.padding(horizontal = 4.dp),
                    )
                } else {
                    GroupCard {
                        if (!form.hasLabels) {
                            LabelRow(
                                stringResource(R.string.filters_place_none), tint = null, isChecked = form.places.isEmpty(), check = NimbraIcon.Done, divider = false,
                                onClick = {
                                    form.pick(null)
                                    close()
                                },
                            )
                        }
                        for (label in labels) {
                            LabelRow(
                                label.name, tint = labelTint(label), isChecked = label.id in form.places, check = NimbraIcon.Done,
                                divider = !form.hasLabels || label != labels.first(),
                                onClick = {
                                    form.pick(label.id)
                                    if (!form.hasLabels) close()
                                },
                            )
                        }
                    }
                }
            }
            if (form.hasLabels) PrimaryButton(stringResource(R.string.done), close)
        }
    }
}
