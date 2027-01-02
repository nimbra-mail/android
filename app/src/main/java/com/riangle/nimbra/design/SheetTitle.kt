package com.riangle.nimbra.design

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The title of a short sheet, under its drag handle: no Close beside it, as the handle, Back and
 * a tap outside put it away (iOS: a centred NavTitle).
 */
@Composable
fun SheetTitle(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Box(modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 20.dp, end = 20.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
        NavTitle(title, subtitle = subtitle)
    }
}

/**
 * A sheet's handle drawn over its page, for one whose page goes up to its top. Material's own
 * ([androidx.compose.material3.ModalBottomSheet]'s dragHandle) lets TalkBack close the sheet;
 * so does this one, with [onDismiss].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetHandle(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    BottomSheetDefaults.DragHandle(
        modifier.semantics {
            dismiss {
                onDismiss()
                true
            }
        },
        color = NimbraTheme.colors.textFaint,
    )
}
