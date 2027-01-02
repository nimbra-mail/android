package com.riangle.nimbra.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Whose mail a row is, in a list of several accounts: the account's name there and its colour. */
@Immutable
data class AccountMark(val name: String, val color: Color?)

/**
 * Settings › Appearance › Account names: each account's mark for its rows in a list of several
 * accounts, by account id; empty while the switch is off or with one account.
 */
val LocalAccountMarks = staticCompositionLocalOf<Map<String, AccountMark>> { emptyMap() }

/** How much lower a row's avatar is under the account's line, to stay in the row's middle. */
internal val AccountLineAvatarDrop = 3.dp

/**
 * The first line of a row in a list of several accounts: whose mail it is, its colour and name,
 * with the time across from it. Who wrote and the subject below keep the whole width. TalkBack
 * reads it after them ([RowAccountSaid]). (iOS: RowAccountLine.)
 */
@Composable
internal fun RowAccountLine(account: AccountMark, time: String) {
    val colors = NimbraTheme.colors
    Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
        if (account.color != null) {
            Box(Modifier.size(7.dp).background(account.color, CircleShape))
            Spacer(Modifier.width(6.dp))
        }
        Text(account.name, style = NimbraTextStyle.Footnote.style, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(time, style = NimbraTextStyle.Footnote.style, color = colors.textTertiary, maxLines = 1)
    }
}

/** What [RowAccountLine] shows, for TalkBack: the last thing in the row, so it is read last. */
@Composable
internal fun RowAccountSaid(account: AccountMark, time: String) {
    Box(Modifier.semantics { text = AnnotatedString("${account.name}, $time") })
}
