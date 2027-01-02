package com.riangle.nimbra.features.thread

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.ListRow
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTheme
import kotlinx.coroutines.launch

/**
 * A tapped phone number: Call (or Message, when the link is for a text) and Copy Number, each
 * showing what it acts on. Call opens the phone app with the number written, for the person to
 * start: Nimbra never calls by itself and asks for no permission. On a device with no app for
 * it (many tablets), the number can still be copied.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneSheet(phone: PhoneLink, onDismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    val context = LocalContext.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val intent = remember(phone) { phone.intent() }
    val opens = remember(phone) { intent.resolveActivity(context.packageManager) != null }
    val close: (then: () -> Unit) -> Unit = { then -> scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss(); then() } }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp).navigationBarsPadding(),
        ) {
            GroupCard {
                if (opens) {
                    val isCall = phone.action == PhoneLink.Action.Call
                    ListRow(
                        stringResource(if (isCall) R.string.call_number else R.string.message_number, phone.number),
                        icon = if (isCall) NimbraIcon.Phone else NimbraIcon.Send,
                        divider = false,
                        onClick = { close { open(context, intent) } },
                    )
                }
                ListRow(
                    stringResource(R.string.copy_number),
                    icon = NimbraIcon.Copy,
                    divider = opens,
                    onClick = { close { copy(context, phone.number) } },
                )
            }
        }
    }
}

/** The phone app with the number written, or a new text to it; the person starts either. */
private fun PhoneLink.intent(): Intent = when (action) {
    PhoneLink.Action.Call -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", dialled, null))
    PhoneLink.Action.Message -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", dialled, null))
}

private fun open(context: Context, intent: Intent) {
    // The app may have gone, or be off for this profile, since it was found.
    runCatching { context.startActivity(intent) }
}
