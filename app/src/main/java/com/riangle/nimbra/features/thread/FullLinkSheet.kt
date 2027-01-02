package com.riangle.nimbra.features.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.PrimaryButton
import com.riangle.nimbra.design.SheetTitle
import com.riangle.nimbra.features.thread.web.MailNavigation
import kotlinx.coroutines.launch

/**
 * A shortened link's exact address, selectable and scrollable before leaving the app (iOS:
 * `FullLinkSheet`): its host as it really is (a look-alike in its `xn--` form), the address in
 * full, and Copy Link and Open Link.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullLinkSheet(url: String, open: () -> Unit, copyLink: () -> Unit, onDismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: (then: () -> Unit) -> Unit = { then -> scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss(); then() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.textFaint) },
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            SheetTitle(stringResource(R.string.full_link))
            // As tall as the address, which scrolls once it is longer than the screen.
            SelectionContainer(Modifier.weight(1f, fill = false)) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(MailNavigation.shownHost(url), style = NimbraTextStyle.Headline.style, color = colors.textPrimary)
                    Text(
                        url,
                        style = NimbraTextStyle.Mono.style,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surfaceHover, RoundedCornerShape(14.dp))
                            .padding(16.dp),
                    )
                }
            }
            Column(
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val shape = RoundedCornerShape(14.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(shape)
                        .background(colors.surfaceHover, shape)
                        .clickable(role = Role.Button, onClick = copyLink),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.copy_link), style = NimbraTextStyle.Headline.style, color = colors.accent)
                }
                PrimaryButton(stringResource(R.string.open_link), { close(open) })
            }
        }
    }
}
