package com.riangle.nimbra.features.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.riangle.nimbra.R
import com.riangle.nimbra.core.Authenticity
import com.riangle.nimbra.core.MailMessage
import com.riangle.nimbra.design.Icon
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.NimbraTextStyle
import com.riangle.nimbra.design.NimbraTheme
import com.riangle.nimbra.design.SenderAvatar

/**
 * The line standing in for a long conversation's middle messages ([Folding.hidden]), as the
 * Mac draws it (iOS: HiddenMessages): their senders' faces, overlapping, how many there are and
 * who from. A tap shows them, folded; TalkBack says what it does.
 */
@Composable
fun HiddenMessages(messages: List<MailMessage>, reveal: () -> Unit) {
    val colors = NimbraTheme.colors
    val resources = LocalContext.current.resources
    val senders = Folding.senders(messages)
    val words = object : Folding.NameWords {
        override fun two(a: String, b: String) = resources.getString(R.string.names_two, a, b)
        override fun three(a: String, b: String, c: String) = resources.getString(R.string.names_three, a, b, c)
        override fun others(a: String, b: String, count: Int) = resources.getQuantityString(R.plurals.names_others, count, a, b, count)
    }
    val hint = stringResource(R.string.shows_hidden_messages)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = hint, onClick = reveal)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.offset(x = (-2).dp), horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
            for (person in senders.take(3)) {
                val message = messages.firstOrNull { it.from.address == person.address }
                Box(Modifier.background(colors.bgList, CircleShape).padding(2.dp)) {
                    SenderAvatar(
                        name = person.name, address = person.address,
                        authenticity = message?.authenticity ?: Authenticity.UNKNOWN,
                        ownCopy = message?.ownCopy ?: false, size = 24.dp,
                    )
                }
            }
        }
        Text(
            pluralStringResource(R.plurals.hidden_messages, messages.size, messages.size),
            style = NimbraTextStyle.SubheadMedium.style,
            color = colors.textSecondary,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            stringResource(R.string.hidden_from, Folding.names(senders, words)),
            style = NimbraTextStyle.Subhead.style,
            color = colors.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(NimbraIcon.UpDown, size = 14.dp, tint = colors.textFaint)
    }
}
