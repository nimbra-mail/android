package com.riangle.nimbra.features.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.design.ColorSwatches
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SenderAvatar
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.palette
import com.riangle.nimbra.model.pickAvatarColor

/** Whether the message's sender has an address a colour can be picked for. */
val MailMessage.hasAvatarColor: Boolean get() = '@' in from.address

/**
 * Avatar color, from the sender's menu in a message's details, as in the Mac's message menu:
 * the colour behind their initials wherever they show, for [address] (the account's own on the
 * user's mail). Each swatch is kept as it is tapped; the avatar shows it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvatarColorSheet(model: AppModel, message: MailMessage, address: String, onDismiss: () -> Unit) {
    val colors = NimbraTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.avatar_color), style = NimbraTextStyle.Headline.style, color = colors.textPrimary,
                modifier = Modifier.semantics { heading() },
            )
            SenderAvatar(
                name = message.from.name, address = message.from.address,
                authenticity = message.authenticity, ownCopy = message.ownCopy, size = 64.dp,
            )
            Text(
                message.from.name.ifBlank { message.from.address },
                style = NimbraTextStyle.SubheadMedium.style, color = colors.textSecondary,
            )
            GroupCard {
                ColorSwatches(model.palette(), model.avatarColors.of(address), { model.pickAvatarColor(address, it) }, Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
            }
        }
    }
}
