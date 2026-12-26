package com.riangle.nimbra.features.filters

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.app.regular.ComposeSheet
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.closeFilterForm

/**
 * "Filter messages like this": a new filter's page as a sheet over its conversation, which is
 * there again once it is saved or closed. On a tablet ([centred], the window [width] by
 * [height] dp) the centred page Settings is there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(model: AppModel, state: AppState, centred: Boolean, width: Float, height: Float) {
    val open = state.filterForm?.takeIf { it.source != null }
    /** The one shown, kept while the sheet goes down after it closed. */
    var shown by remember { mutableStateOf(open) }
    val form = open ?: shown ?: return
    if (centred) {
        LaunchedEffect(open) { shown = open }
        if (open == null) return
        ComposeSheet(width, height) {
            Box(Modifier.fillMaxSize().background(NimbraTheme.colors.surfaceRaised).padding(top = 8.dp)) {
                BackHandler { model.closeFilterForm(form) }
                FilterFormScreen(model, state, form, SheetLeading.Close) { model.closeFilterForm(form) }
            }
        }
        return
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(open) {
        if (open == null) sheet.hide()
        shown = open
    }
    ModalBottomSheet(
        onDismissRequest = { model.closeFilterForm(form) },
        sheetState = sheet,
        containerColor = NimbraTheme.colors.surfaceRaised,
        contentColor = NimbraTheme.colors.textPrimary,
        dragHandle = null,
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            FilterFormScreen(model, state, form, SheetLeading.Close) { model.closeFilterForm(form) }
            BottomSheetDefaults.DragHandle(Modifier.align(Alignment.TopCenter).offset(y = (-16).dp), color = NimbraTheme.colors.textFaint)
        }
    }
}
